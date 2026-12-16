import type { Annotation, Locator, ReaderSettings } from '../host/Host';
import {
  contextOf,
  cutQuote,
  findQuote,
  offsetOf,
  rangeFromOffsets,
  sameText,
  textMap,
  type TextMap,
} from './text';
import { normalizeQuote, type QuoteItem } from './normalizeQuote';
import { editingOutline, highlightCss } from './types';
import type { AnnotationSurface, Box, RenderedHighlight, SelectionInfo } from './types';

interface Hooks {
  goToPage: (page: number) => Promise<void>;
  currentPosition: () => Locator | null;
}

interface Drawn {
  id: string;
  colour: number;
  range: Range;
}

/** The text-layer pieces a range covers, with their place on the page, for `normalizeQuote`. */
function itemsOf(range: Range): QuoteItem[] {
  const items: QuoteItem[] = [];
  const root = range.commonAncestorContainer;
  const walker = document.createTreeWalker(
    root.nodeType === Node.TEXT_NODE ? root.parentNode! : root,
    NodeFilter.SHOW_TEXT,
  );
  let previous: { item: QuoteItem; top: number; bottom: number } | null = null;
  for (let n = walker.nextNode() as Text | null; n; n = walker.nextNode() as Text | null) {
    if (!range.intersectsNode(n)) continue;
    const from = n === range.startContainer ? range.startOffset : 0;
    const to = n === range.endContainer ? range.endOffset : n.data.length;
    const str = n.data.slice(from, to);
    if (!str) continue;
    const piece = document.createRange();
    piece.setStart(n, from);
    piece.setEnd(n, to);
    const r = piece.getBoundingClientRect();
    const item: QuoteItem = r.width > 0 ? { str, x: r.left, width: r.width } : { str };
    // A piece that starts below the middle of the previous one is on a new line.
    if (previous && r.height > 0 && r.top > previous.top + (previous.bottom - previous.top) / 2)
      previous.item.hasEOL = true;
    if (r.height > 0) previous = { item, top: r.top, bottom: r.bottom };
    items.push(item);
  }
  return items;
}

/**
 * Highlights of a PDF page, drawn over the pdf.js text layer. A position is `{ page, start, end }`: character
 * offsets in the text of the page's text layer (nodes joined in order).
 */
export class PdfSurface implements AnnotationSurface {
  private stage: HTMLElement | null = null;
  private textDiv: HTMLElement | null = null;
  private map: TextMap | null = null;
  private page = 1;
  private total = 1;
  private list: Annotation[] = [];
  private drawn: Drawn[] = [];
  private notFound = new Set<string>();
  private selectionListeners: Array<(s: SelectionInfo | null) => void> = [];
  private tapListeners: Array<(id: string, box: Box) => void> = [];
  private relayoutListeners: Array<() => void> = [];
  private lastSelection = '';
  private textFlag: boolean | null = null;

  constructor(private readonly hooks: Hooks) {
    // At once (a key pressed right after the drag needs the selection) and again once the browser settled it.
    const check = () => {
      this.checkSelection();
      setTimeout(() => this.checkSelection(), 0);
    };
    document.addEventListener('pointerup', check);
    document.addEventListener('mouseup', check);
    let timer: ReturnType<typeof setTimeout> | undefined;
    document.addEventListener('selectionchange', () => {
      clearTimeout(timer);
      timer = setTimeout(() => this.checkSelection(), 350);
    });
    document.addEventListener('pointerdown', (e) => {
      if (this.textDiv?.contains(e.target as Node)) {
        this.lastSelection = '';
        this.selectionListeners.forEach((l) => l(null));
      }
    });
  }

  /** The reader drew a page: its text layer is ready. */
  pageRendered(stage: HTMLElement, textDiv: HTMLElement, page: number, total: number): void {
    this.stage = stage;
    this.textDiv = textDiv;
    this.page = page;
    this.total = total;
    this.map = textMap(textDiv);
    this.textFlag = this.map.text.trim().length > 0;
    this.draw();
  }

  textAvailable(): boolean {
    return this.textFlag !== false;
  }
  onSelection(l: (s: SelectionInfo | null) => void) {
    this.selectionListeners.push(l);
  }
  onHighlightTap(l: (id: string, box: Box) => void) {
    this.tapListeners.push(l);
  }
  onRelayout(l: () => void) {
    this.relayoutListeners.push(l);
  }

  setHighlights(list: Annotation[]): void {
    this.list = list.filter((a) => a.kind === 'highlight');
    this.draw();
  }

  private checkSelection(): void {
    const root = this.textDiv;
    const map = this.map;
    const sel = document.getSelection();
    if (!root || !map || !sel || sel.isCollapsed || sel.rangeCount === 0) return;
    const range = sel.getRangeAt(0);
    if (!root.contains(range.startContainer) || !root.contains(range.endContainer)) return;
    const exact = cutQuote(normalizeQuote(itemsOf(range)));
    if (!exact.trim()) return;
    const start = offsetOf(root, range.startContainer, range.startOffset);
    const end = start + range.toString().length;
    const key = `${this.page}:${start}:${end}`;
    if (key === this.lastSelection) return;
    this.lastSelection = key;
    const { prefix, suffix } = contextOf(map.text, start, end);
    const locator: Locator = {
      v: 1,
      kind: 'range',
      epub: null,
      pdf: { page: this.page, start, end },
      progression: (this.page - 1) / this.total,
      quote: { exact, prefix, suffix },
    };
    const rects = range.getClientRects();
    const last = rects[rects.length - 1] ?? range.getBoundingClientRect();
    this.selectionListeners.forEach((l) =>
      l({
        locator,
        quote: exact,
        box: { left: last.left, top: last.top, right: last.right, bottom: last.bottom },
        clear: () => {
          sel.removeAllRanges();
          this.lastSelection = '';
        },
      }),
    );
  }

  /** Range of a highlight on the page shown, re-anchored by searching the quote if the offsets are off. */
  private anchorOnPage(a: Annotation): { range: Range; start: number; end: number } | null {
    const root = this.textDiv;
    const map = this.map;
    const pdf = a.locator.pdf;
    if (!root || !map || !pdf || pdf.page !== this.page) return null;
    const exact = a.locator.quote?.exact ?? a.quote ?? '';
    let start = pdf.start ?? 0;
    let end = pdf.end ?? start;
    if (!exact || !sameText(map.text.slice(start, end), exact)) {
      const found = exact
        ? findQuote(map.text, exact, a.locator.quote?.prefix, a.locator.quote?.suffix, start)
        : null;
      if (!found) return null;
      ({ start, end } = found);
    }
    const range = rangeFromOffsets(root, map, start, end);
    return range ? { range, start, end } : null;
  }

  private outlined: string | null = null;
  outline(id: string | null): void {
    if (id === this.outlined) return;
    this.outlined = id;
    this.draw();
  }

  private draw(): void {
    const stage = this.stage;
    if (!stage) return;
    stage.querySelectorAll('[data-leggio-highlights]').forEach((n) => n.remove());
    this.drawn = [];
    this.notFound.clear();
    const layer = document.createElement('div');
    layer.dataset.leggioHighlights = '';
    // No z-index: a stacking context would isolate the pieces' multiply blend from the page below.
    layer.style.cssText = 'position:absolute;left:0;top:0;width:0;height:0;';
    const origin = stage.getBoundingClientRect();
    for (const a of this.list) {
      if (a.locator.pdf?.page !== this.page) continue;
      const anchored = this.anchorOnPage(a);
      if (!anchored) {
        this.notFound.add(a.id);
        continue;
      }
      this.drawn.push({ id: a.id, colour: a.color ?? 1, range: anchored.range });
      for (const rect of anchored.range.getClientRects()) {
        if (rect.width < 1) continue;
        const piece = document.createElement('div');
        piece.dataset.testid = `highlight-${a.id}`;
        piece.dataset.colour = String(a.color ?? 1);
        if (a.readOnly) {
          piece.dataset.overlay = 'true';
          piece.dataset.owner = a.profileId ?? '';
          piece.dataset.faded = 'true';
        }
        piece.style.cssText =
          `position:absolute;left:${rect.left - origin.left}px;top:${rect.top - origin.top}px;` +
          `width:${rect.width}px;height:${rect.height}px;` +
          `${highlightCss(a.color, !!a.readOnly)}cursor:pointer;` +
          (a.id === this.outlined ? `outline:${editingOutline()};` : '');
        piece.addEventListener('click', (e) => {
          const p = { left: e.clientX, top: e.clientY, right: e.clientX, bottom: e.clientY };
          this.tapListeners.forEach((l) => l(a.id, p));
        });
        layer.append(piece);
      }
    }
    stage.append(layer);
    this.relayoutListeners.forEach((l) => l());
  }

  async resolve(a: Annotation): Promise<Locator | null> {
    if (!a.locator.pdf) return null;
    // Only the page shown has its text layer: other pages are taken as anchored until they are visited.
    if (a.locator.pdf.page !== this.page) return a.locator;
    const anchored = this.anchorOnPage(a);
    if (!anchored) return null;
    return { ...a.locator, pdf: { ...a.locator.pdf, start: anchored.start, end: anchored.end } };
  }

  highlights(): RenderedHighlight[] {
    return this.drawn.map((d) => ({ id: d.id, colour: d.colour, text: d.range.toString() }));
  }

  anchorBox(id: string): Box | null {
    const d = this.drawn.find((x) => x.id === id);
    const r = d?.range.getClientRects()[0];
    return r ? { left: r.left, top: r.top, right: r.right, bottom: r.bottom } : null;
  }

  currentPosition(): Locator | null {
    const p = this.hooks.currentPosition();
    return p ? { ...p, kind: 'position' } : null;
  }

  isOnPage(locator: Locator): boolean {
    return locator.pdf?.page === this.page;
  }

  async jumpTo(locator: Locator): Promise<void> {
    if (locator.pdf) await this.hooks.goToPage(locator.pdf.page);
  }

  applyLayout(settings: ReaderSettings): void {
    void settings;
    // PDF zoom and cropping belong to the settings module.
  }
}
