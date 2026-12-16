// eslint-disable-next-line @typescript-eslint/ban-ts-comment
// @ts-nocheck -- foliate-js is untyped JavaScript
import type { Annotation, Locator, ReaderSettings } from '../host/Host';
import { contextOf, cutQuote, findQuote, offsetOf, rangeFromOffsets, sameText, textMap } from './text';
import { editingOutline, highlightCss } from './types';
import type { AnnotationSurface, Box, RenderedHighlight, SelectionInfo } from './types';

interface Hooks {
  view: unknown;
  visibleRange: () => Range | null;
  position: () => Locator | null;
  goToCfi: (cfi: string) => Promise<void>;
}

interface Drawn {
  id: string;
  colour: number;
  range: Range;
  doc: Document;
}

const LAYER = 'data-leggio-highlights';

/**
 * Highlights of an EPUB. Pieces are drawn as absolutely positioned elements inside the content document
 * (foliate's own overlayer lives in a closed shadow root, which tests and taps cannot reach).
 */
export class EpubSurface implements AnnotationSurface {
  private list: Annotation[] = [];
  private colours: Record<number, string> = {};
  private docs = new Map<Document, number>();
  private drawn: Drawn[] = [];
  private tempDocs = new Map<number, Promise<Document>>();
  private resolved = new Map<string, Promise<Locator | null>>();
  private selectionListeners: Array<(s: SelectionInfo | null) => void> = [];
  private tapListeners: Array<(id: string, box: Box) => void> = [];
  private relayoutListeners: Array<() => void> = [];
  private token = 0;
  private lastSelection = '';

  constructor(private readonly hooks: Hooks) {
    const view = hooks.view;
    view.addEventListener('load', (e) => this.attach(e.detail.doc, e.detail.index));
    window.addEventListener('resize', () => this.relayout());
  }

  /** Called by the reader once foliate's renderer exists (the view's own `relocate` fires after layout). */
  watchRenderer(): void {
    this.hooks.view.renderer.addEventListener('relocate', () => this.relayout());
    for (const c of this.hooks.view.renderer.getContents?.() ?? []) this.attach(c.doc, c.index);
  }

  private attach(doc: Document, index: number): void {
    if (this.docs.has(doc)) return;
    this.docs.set(doc, index);
    const check = () => this.checkSelection(doc, index);
    doc.addEventListener('pointerup', () => setTimeout(check, 0));
    doc.addEventListener('mouseup', () => setTimeout(check, 0));
    let timer: ReturnType<typeof setTimeout> | undefined;
    doc.addEventListener('selectionchange', () => {
      clearTimeout(timer);
      timer = setTimeout(check, 350);
    });
    doc.addEventListener('pointerdown', () => {
      this.lastSelection = '';
      this.selectionListeners.forEach((l) => l(null));
    });
    const win = doc.defaultView;
    if (win && 'ResizeObserver' in win)
      new win.ResizeObserver(() => this.relayout()).observe(doc.documentElement);
    this.relayout();
  }

  private frameOffset(doc: Document): { x: number; y: number } {
    const r = doc.defaultView?.frameElement?.getBoundingClientRect();
    return { x: r?.left ?? 0, y: r?.top ?? 0 };
  }

  private checkSelection(doc: Document, index: number): void {
    const sel = doc.getSelection();
    if (!sel || sel.isCollapsed || sel.rangeCount === 0) return;
    const range = sel.getRangeAt(0);
    const exact = cutQuote(range.toString());
    if (!exact.trim()) return;
    const key = `${index}:${exact}:${range.startOffset}`;
    if (key === this.lastSelection) return;
    this.lastSelection = key;
    const root = doc.body;
    const map = textMap(root);
    const start = offsetOf(root, range.startContainer, range.startOffset);
    const end = start + range.toString().length;
    const { prefix } = contextOf(map.text, start, end);
    const { suffix } = contextOf(map.text, start, end);
    const chapter = this.hooks.view.getProgressOf(index, range)?.tocItem?.label?.trim();
    const locator: Locator = {
      v: 1,
      kind: 'range',
      epub: { cfi: this.hooks.view.getCFI(index, range) },
      pdf: null,
      progression: this.progressionOf(index, start, map.text.length),
      ...(chapter ? { chapter } : {}),
      quote: { exact, prefix, suffix },
    };
    const rects = range.getClientRects();
    const last = rects[rects.length - 1] ?? range.getBoundingClientRect();
    const o = this.frameOffset(doc);
    const box = {
      left: o.x + last.left,
      top: o.y + last.top,
      right: o.x + last.right,
      bottom: o.y + last.bottom,
    };
    const info: SelectionInfo = {
      locator,
      quote: exact,
      box,
      clear: () => {
        sel.removeAllRanges();
        this.lastSelection = '';
      },
    };
    this.selectionListeners.forEach((l) => l(info));
  }

  private progressionOf(index: number, offset: number, length: number): number {
    const bounds: number[] = this.hooks.view.getSectionFractions();
    const from = bounds[index] ?? 0;
    const span = (bounds[index + 1] ?? from) - from;
    return Math.min(1, Math.max(0, from + (length ? offset / length : 0) * span));
  }

  onSelection(l) {
    this.selectionListeners.push(l);
  }
  onHighlightTap(l) {
    this.tapListeners.push(l);
  }
  onRelayout(l) {
    this.relayoutListeners.push(l);
  }
  textAvailable() {
    return true;
  }

  setHighlights(list: Annotation[], colours: Record<number, string>): void {
    const next = list.filter((a) => a.kind === 'highlight');
    const same = JSON.stringify([next, colours]) === JSON.stringify([this.list, this.colours]);
    this.list = next;
    this.colours = colours;
    if (!same) this.relayout();
  }

  private outlined: string | null = null;
  outline(id: string | null): void {
    if (id === this.outlined) return;
    this.outlined = id;
    this.relayout();
  }

  private relayoutTimer: ReturnType<typeof setTimeout> | undefined;
  private relayout(): void {
    clearTimeout(this.relayoutTimer);
    this.relayoutTimer = setTimeout(() => void this.draw(), 30);
  }

  private async draw(): Promise<void> {
    const token = ++this.token;
    const resolved = await Promise.all(this.list.map(async (a) => [a, await this.resolve(a)] as const));
    if (token !== this.token) return;
    const drawn: Drawn[] = [];
    for (const [doc, index] of this.docs) {
      if (!doc.defaultView) continue;
      // The layer and its pieces stay in the DOM across redraws: pieces are updated in place, so a
      // piece found a moment ago is never detached by a relayout (stable for tests and for taps).
      let layer = doc.querySelector<HTMLElement>(`[${LAYER}]`);
      if (!layer) {
        layer = doc.createElement('div');
        layer.setAttribute(LAYER, '');
        layer.style.cssText = 'position:absolute;left:0;top:0;width:0;height:0;z-index:2147483000;';
        doc.documentElement.append(layer);
      }
      const old = new Map<string, HTMLElement>();
      for (const child of Array.from(layer.children) as HTMLElement[])
        old.set(child.dataset.key ?? '', child);
      const keep = new Set<HTMLElement>();
      const win = doc.defaultView;
      for (const [a, loc] of resolved) {
        if (!loc?.epub) continue;
        let range: Range | null;
        try {
          const r = this.hooks.view.resolveCFI(loc.epub.cfi);
          if (r.index !== index) continue;
          range = r.anchor(doc);
        } catch {
          continue;
        }
        if (!range) continue;
        drawn.push({ id: a.id, colour: a.color ?? 1, range, doc });
        let n = 0;
        for (const rect of range.getClientRects()) {
          if (rect.width < 1) continue;
          const key = `${a.id}:${n++}`;
          let piece = old.get(key);
          if (!piece) {
            piece = doc.createElement('div');
            piece.dataset.key = key;
            piece.addEventListener('click', (e) => {
              e.stopPropagation();
              const o = this.frameOffset(doc);
              this.tapListeners.forEach((l) =>
                l(piece!.dataset.annotationId ?? '', {
                  left: o.x + e.clientX,
                  top: o.y + e.clientY,
                  right: o.x + e.clientX,
                  bottom: o.y + e.clientY,
                }),
              );
            });
            layer.append(piece);
          }
          keep.add(piece);
          piece.dataset.annotationId = a.id;
          piece.dataset.testid = `highlight-${a.id}`;
          piece.dataset.colour = String(a.color ?? 1);
          if (a.readOnly) {
            piece.dataset.overlay = 'true';
            piece.dataset.owner = a.profileId ?? '';
            piece.dataset.faded = 'true';
          } else {
            delete piece.dataset.overlay;
            delete piece.dataset.owner;
            delete piece.dataset.faded;
          }
          const css =
            `position:absolute;left:${rect.left + win.scrollX}px;top:${rect.top + win.scrollY}px;` +
            `width:${rect.width}px;height:${rect.height}px;` +
            `${highlightCss(a.color, !!a.readOnly)}cursor:pointer;pointer-events:auto;` +
            (a.readOnly ? 'border-bottom:2px dashed currentColor;' : '') +
            (a.id === this.outlined ? `outline:${editingOutline()};` : '');
          if (piece.style.cssText !== css) piece.style.cssText = css;
        }
      }
      for (const el of old.values()) if (!keep.has(el)) el.remove();
    }
    this.drawn = drawn;
    this.relayoutListeners.forEach((l) => l());
  }

  private viewBox(): DOMRect | null {
    return document.querySelector('[data-testid="reader-view"]')?.getBoundingClientRect() ?? null;
  }

  private visible(d: Drawn): DOMRect | null {
    const o = this.frameOffset(d.doc);
    const v = this.viewBox();
    for (const r of d.range.getClientRects()) {
      if (r.width < 1) continue;
      const left = o.x + r.left;
      const top = o.y + r.top;
      if (v && left < v.right && left + r.width > v.left && top < v.bottom && top + r.height > v.top)
        return new DOMRect(left, top, r.width, r.height);
    }
    return null;
  }

  highlights(): RenderedHighlight[] {
    return this.drawn
      .filter((d) => this.visible(d))
      .map((d) => ({ id: d.id, colour: d.colour, text: d.range.toString() }));
  }

  anchorBox(id: string): Box | null {
    const d = this.drawn.find((x) => x.id === id);
    const r = d && this.visible(d);
    return r ? { left: r.left, top: r.top, right: r.right, bottom: r.bottom } : null;
  }

  currentPosition(): Locator | null {
    const p = this.hooks.position();
    return p ? { ...p, kind: 'position' } : null;
  }

  isOnPage(locator: Locator): boolean {
    const visible = this.hooks.visibleRange();
    if (!visible || !locator.epub) return false;
    try {
      const r = this.hooks.view.resolveCFI(locator.epub.cfi);
      const doc = visible.startContainer.ownerDocument;
      if (this.docs.get(doc) !== r.index) return false;
      const target = r.anchor(doc);
      return visible.comparePoint(target.startContainer, target.startOffset) === 0;
    } catch {
      return false;
    }
  }

  async jumpTo(locator: Locator): Promise<void> {
    if (locator.epub) await this.hooks.goToCfi(locator.epub.cfi);
  }

  private sectionDoc(index: number): Promise<Document> {
    let p = this.tempDocs.get(index);
    if (!p) {
      p = this.hooks.view.book.sections[index].createDocument();
      this.tempDocs.set(index, p);
    }
    return p;
  }

  resolve(a: Annotation): Promise<Locator | null> {
    const key = `${a.id}:${a.locator.epub?.cfi}:${a.locator.quote?.exact}`;
    let p = this.resolved.get(key);
    if (!p) {
      p = this.resolveNow(a).catch(() => null);
      this.resolved.set(key, p);
    }
    return p;
  }

  private async resolveNow(a: Annotation): Promise<Locator | null> {
    const loc = a.locator;
    if (!loc.epub) return null;
    const exact = loc.quote?.exact ?? a.quote;
    const target = this.hooks.view.resolveCFI(loc.epub.cfi);
    const doc = await this.sectionDoc(target.index);
    let hint = 0;
    try {
      const range = target.anchor(doc);
      if (range) {
        if (!exact || sameText(range.toString(), exact)) return loc;
        hint = offsetOf(doc.body, range.startContainer, range.startOffset);
      }
    } catch {
      // the CFI does not fit this document: search the text instead
    }
    if (!exact) return null;
    const map = textMap(doc.body);
    const found = findQuote(map.text, exact, loc.quote?.prefix, loc.quote?.suffix, hint);
    if (!found) return null;
    const range = rangeFromOffsets(doc.body, map, found.start, found.end);
    if (!range) return null;
    return { ...loc, epub: { cfi: this.hooks.view.getCFI(target.index, range) } };
  }

  /** Font size, family and scroll mode of the settings (the settings panel proper is another module). */
  applyLayout(s: ReaderSettings): void {
    const renderer = this.hooks.view.renderer;
    renderer.setStyles?.(
      `html{font-size:${s.fontSizePercent}% !important}` +
        `body,p{font-family:${s.fontFamily === 'sans' ? 'system-ui, Arial, sans-serif' : 'Georgia, "Times New Roman", serif'} !important;line-height:${s.lineSpacing} !important}`,
    );
    renderer.setAttribute('flow', s.scrollMode === 'continuous' ? 'scrolled' : 'paginated');
    this.relayout();
  }
}
