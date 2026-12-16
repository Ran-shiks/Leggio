// eslint-disable-next-line @typescript-eslint/ban-ts-comment
// @ts-nocheck -- foliate-js is untyped JavaScript
import '../../vendor/foliate-js/view.js';
import { EPUB } from '../../vendor/foliate-js/epub.js';
import {
  configure,
  ZipReader,
  BlobReader,
  TextWriter,
  BlobWriter,
} from '../../vendor/foliate-js/vendor/zip.js';
import { DEFAULT_SETTINGS, type BookInfo, type Locator, type ReaderSettings } from '../host/Host';
import { trimContext } from '../search/excerpt';
import { bookCss, MARGIN_RATIO } from '../settings/styles';
import { ReadingSpeed } from '../toc/readingSpeed';
import type { BookReader, ReaderPosition, SearchHit, TocItem } from './BookReader';
import { sanitizeBookData } from './sanitize';
import { sha1 } from './sha1';
import { EpubSurface } from '../annotations/EpubSurface';
import type { AnnotationSurface } from '../annotations/types';

async function openEpub(file: Blob) {
  configure({ useWebWorkers: false });
  const reader = new ZipReader(new BlobReader(file));
  const entries = await reader.getEntries();
  const map = new Map(entries.map((e) => [e.filename, e]));
  const load =
    (f) =>
    (name, ...args) =>
      map.has(name) ? f(map.get(name), ...args) : null;
  const loader = {
    entries,
    loadText: load((e) => e.getData(new TextWriter())),
    loadBlob: load((e, type) => e.getData(new BlobWriter(type))),
    getSize: (name) => map.get(name)?.uncompressedSize ?? 0,
    // The browser's SHA-1 exists only in secure contexts; plain-HTTP LAN pages need the fallback.
    sha1: globalThis.crypto?.subtle ? undefined : async (text: string) => sha1(text),
  };
  return new EPUB(loader).init();
}

export class EpubReader implements BookReader {
  private view = document.createElement('foliate-view');
  private readonly surface = new EpubSurface({
    view: this.view,
    visibleRange: () => this.range,
    position: () => this.position?.locator ?? null,
    goToCfi: async (cfi: string) => {
      this.jumpTarget = null;
      this.releaseHold();
      await this.view.goTo(cfi);
    },
  });
  private position: ReaderPosition | null = null;
  private range: Range | null = null;
  private listeners: Array<(p: ReaderPosition, initial: boolean) => void> = [];
  private keyListeners: Array<(e: KeyboardEvent) => void> = [];
  private docListeners: Array<(doc: Document) => void> = [];
  private ready = false;
  /** After a jump the position is the target itself (the page holding it starts a little earlier). */
  private jumpTarget: number | null = null;
  private settings: ReaderSettings = DEFAULT_SETTINGS;
  private container!: HTMLElement;
  private tocItems: Array<{ item: TocItem; href: string; raw: object }> = [];
  private sectionChars = new Map<number, number>();
  private speed = new ReadingSpeed();
  private turning = false;
  private turnedAt = Date.now();
  private sectionFraction = 0;
  private sectionIndex = 0;
  private marked: string[] = [];
  private hitCfis: string[] = [];
  /** True while a re-flow is in progress: relocations are held and the passage in `anchorCfi` is restored at the end. */
  private holding = false;
  private anchorCfi: string | null = null;
  private heldRelocate: unknown = null;
  private pendingRelayouts = 0;

  async open(book: BookInfo, container: HTMLElement, start: Locator | null): Promise<void> {
    const response = await fetch(book.fileUrl);
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const epub = await openEpub(await response.blob());
    epub.transformTarget?.addEventListener('data', (e) => sanitizeBookData(e.detail));
    this.view.style.cssText = 'display:block;width:100%;height:100%';
    this.container = container;
    container.append(this.view);
    // The column changes with the window and with the reading width setting (US-3.16).
    new ResizeObserver(() => this.applyMargins()).observe(container);
    container.addEventListener('wheel', this.onWheel, { passive: false });
    this.view.addEventListener('load', (e) => {
      const doc: Document = e.detail.doc;
      doc.addEventListener('keydown', (k) => this.keyListeners.forEach((l) => l(k)));
      this.docListeners.forEach((l) => l(doc));
      this.sectionChars.set(e.detail.index, doc.body?.textContent?.length ?? 0);
      doc.addEventListener('wheel', this.onWheel, { passive: false });
      const families = [...doc.fonts].map((f) => f.family);
      if (families.some((f) => !this.embedded.has(f))) {
        families.forEach((f) => this.embedded.add(f));
        this.view.renderer.setStyles?.(bookCss(this.settings, [...this.embedded]));
      }
    });
    await this.view.open(epub);
    this.surface.watchRenderer();
    // The view's own relocate event reports the END of the page as progress; we want where the page starts.
    this.view.renderer.addEventListener('relocate', (e) => this.onRelocate(e.detail));
    this.styleRenderer();
    await this.view.init({ lastLocation: start?.epub?.cfi ?? null, showTextStart: true });
    this.ready = true;
    if (this.position) this.listeners.forEach((l) => l(this.position!, true));
  }

  private onRelocate(detail): void {
    if (this.holding) {
      this.heldRelocate = detail; // an intermediate page of a layout that is still changing
      return;
    }
    const { index, range } = detail;
    const bounds: number[] = this.view.getSectionFractions();
    const sectionStart = bounds[index] ?? 0;
    const sectionLength = (bounds[index + 1] ?? sectionStart) - sectionStart;
    const pageStart = sectionStart + (detail.fraction ?? 0) * sectionLength;
    const near = this.jumpTarget !== null && Math.abs(pageStart - this.jumpTarget) < 0.1;
    const progression = Math.min(Math.max(near ? this.jumpTarget! : pageStart, 0), 1);
    const chapter: string | null = this.view.getProgressOf(index, range).tocItem?.label?.trim() || null;
    this.range = range ?? null;
    this.sectionIndex = index;
    this.sectionFraction = detail.fraction ?? 0;
    if (this.turning && this.ready) {
      this.speed.record(range?.toString().length ?? 0, Date.now() - this.turnedAt);
    }
    this.turning = false;
    this.turnedAt = Date.now();
    void this.refreshMarks();
    const locator: Locator = {
      v: 1,
      kind: 'position',
      epub: { cfi: this.view.getCFI(index, range) },
      pdf: null,
      progression,
      ...(chapter ? { chapter } : {}),
    };
    this.position = { locator, progress: { kind: 'epub', percent: Math.round(progression * 100), chapter } };
    if (this.ready) this.listeners.forEach((l) => l(this.position!, false));
  }

  next() {
    this.releaseHold();
    this.jumpTarget = null;
    this.turning = true;
    return this.view.next();
  }
  prev() {
    this.releaseHold();
    this.jumpTarget = null;
    this.turning = true;
    return this.view.prev();
  }
  async goToFraction(fraction: number) {
    this.releaseHold();
    this.jumpTarget = fraction;
    await this.view.goToFraction(fraction);
  }
  goToPage() {
    return Promise.resolve();
  }
  /** Text of the page shown; a line break separates one block (heading, paragraph) from the next. */
  visibleText() {
    const range = this.range;
    if (!range) return '';
    const doc = range.startContainer.ownerDocument;
    if (!doc) return range.toString();
    const walker = doc.createTreeWalker(range.commonAncestorContainer, NodeFilter.SHOW_TEXT);
    const BLOCK = 'p,h1,h2,h3,h4,h5,h6,li,blockquote,div,section,pre,td,tr,dt,dd';
    let out = '';
    let lastBlock: Element | null = null;
    for (let node = walker.nextNode() as Text | null; node; node = walker.nextNode() as Text | null) {
      if (!range.intersectsNode(node)) continue;
      const start = node === range.startContainer ? range.startOffset : 0;
      const end = node === range.endContainer ? range.endOffset : node.length;
      const piece = node.data.slice(start, end);
      if (!piece) continue;
      const block = node.parentElement?.closest(BLOCK) ?? null;
      if (out && block !== lastBlock) out += '\n';
      out += piece;
      lastBlock = block;
    }
    return out;
  }
  current() {
    return this.position;
  }
  onPosition(l) {
    this.listeners.push(l);
  }
  onKey(l) {
    this.keyListeners.push(l);
  }
  onDocument(l) {
    this.docListeners.push(l);
  }
  annotationSurface(): AnnotationSurface {
    return this.surface;
  }
  close() {
    this.view?.close();
    this.view?.remove();
  }

  async applySettings(settings: ReaderSettings): Promise<void> {
    this.settings = settings;
    if (!this.view?.renderer) return;
    await this.relayout(() => this.styleRenderer());
  }

  /**
   * Changes that move the text (style, margins, column width) re-flow the page. The passage on screen is
   * captured BEFORE the first change of a burst, the relocations of the re-flow are held back, and when the
   * layout has settled the passage is shown again: the result does not depend on how fast the layout runs.
   */
  private async relayout(change: () => void): Promise<void> {
    if (!this.ready) return change();
    if (!this.holding) {
      this.holding = true;
      this.anchorCfi = this.position?.locator.epub?.cfi ?? null;
    }
    this.pendingRelayouts++;
    change();
    await this.layoutSettled();
    if (--this.pendingRelayouts > 0) return; // the last change of the burst restores the passage
    if (this.anchorCfi) {
      this.jumpTarget = null;
      await this.view.goTo(this.anchorCfi);
    }
    if (this.pendingRelayouts > 0) return;
    this.holding = false;
    this.anchorCfi = null;
    const held = this.heldRelocate;
    this.heldRelocate = null;
    if (held) this.onRelocate(held);
  }

  /** The reader goes somewhere else on purpose: the passage held for a re-flow is no longer wanted. */
  private releaseHold(): void {
    this.holding = false;
    this.anchorCfi = null;
    this.heldRelocate = null;
  }

  /** The book's fonts are loaded and the browser has laid the page out again (never waits more than 300 ms). */
  private async layoutSettled(): Promise<void> {
    const doc: Document | undefined = this.view.renderer.getContents?.()[0]?.doc;
    const frames = new Promise<void>((done) =>
      requestAnimationFrame(() => requestAnimationFrame(() => done())),
    );
    const fonts: Promise<unknown> = doc?.fonts?.ready ?? Promise.resolve();
    await Promise.race([Promise.all([fonts, frames]), new Promise((done) => setTimeout(done, 300))]);
  }

  private embedded = new Set<string>();
  private wheelBusy = false;
  private wheelPending: boolean | null = null;

  /** Continuous mode: foliate scrolls one section at a time, so at its edge the wheel moves to the next one. */
  private onWheel = (e: WheelEvent): void => {
    const r = this.view?.renderer;
    if (!r || this.settings.scrollMode !== 'continuous' || e.ctrlKey || Math.abs(e.deltaY) < 1) return;
    const down = e.deltaY > 0;
    const atEdge = down ? r.viewSize - r.end <= 2 : r.start <= 0;
    if (!atEdge) return;
    e.preventDefault();
    if (this.wheelBusy) this.wheelPending = down;
    else void this.crossSection(down);
  };

  private async crossSection(down: boolean): Promise<void> {
    const r = this.view.renderer;
    this.wheelBusy = true;
    this.releaseHold();
    this.jumpTarget = null;
    try {
      await (down ? r.next() : r.prev());
    } finally {
      this.wheelBusy = false;
    }
    const pending = this.wheelPending;
    this.wheelPending = null;
    if (pending !== null && (pending ? r.viewSize - r.end <= 2 : r.start <= 0))
      await this.crossSection(pending);
  }

  private styleRenderer(): void {
    const renderer = this.view.renderer;
    const scrolled = this.settings.scrollMode === 'continuous';
    (this.container.parentElement ?? this.container).dataset.scrollMode = scrolled ? 'continuous' : 'pages';
    renderer.setAttribute('gap', '0%');
    renderer.setAttribute('max-column-count', '1');
    this.applyMargins();
    renderer.setAttribute('flow', scrolled ? 'scrolled' : 'paginated');
    renderer.setStyles?.(bookCss(this.settings, [...this.embedded]));
  }

  private inlineSize(): string {
    const width = this.container.clientWidth || window.innerWidth;
    return `${Math.max(200, Math.round(width * (1 - 2 * MARGIN_RATIO[this.settings.margins])))}px`;
  }

  private applyMargins(): void {
    if (!this.view?.renderer) return;
    // The same value would still make foliate lay the page out again.
    if (this.view.renderer.getAttribute('max-inline-size') !== this.inlineSize())
      this.view.renderer.setAttribute('max-inline-size', this.inlineSize());
  }

  async toc(): Promise<TocItem[]> {
    type Raw = { label?: string; href: string; subitems?: Raw[] };
    const walk = (items: Raw[], prefix: string): TocItem[] =>
      items.map((raw, i) => {
        const id = `${prefix}${i}`;
        const item: TocItem = {
          id,
          label: (raw.label ?? '').trim(),
          children: walk(raw.subitems ?? [], `${id}.`),
        };
        this.tocItems.push({ item, href: raw.href, raw });
        return item;
      });
    this.tocItems = [];
    return walk(this.view.book.toc ?? [], '');
  }

  async goToTocItem(id: string): Promise<void> {
    const entry = this.tocItems.find((e) => e.item.id === id);
    if (!entry) return;
    this.releaseHold();
    this.jumpTarget = null;
    await this.view.goTo(entry.href);
  }

  currentTocId(): string | null {
    if (!this.range) return null;
    const current = this.view.getProgressOf(this.sectionIndex, this.range).tocItem;
    if (!current) return null;
    const found =
      this.tocItems.find((e) => e.raw === current) ?? this.tocItems.find((e) => e.href === current.href);
    return found?.item.id ?? null;
  }

  minutesLeft(): number | null {
    const chars = this.sectionChars.get(this.sectionIndex);
    if (!chars) return null;
    return this.speed.minutesFor(chars * (1 - Math.min(this.sectionFraction, 1)));
  }

  canSearch(): Promise<boolean> {
    return Promise.resolve(true);
  }

  async search(query: string, onHit: (hit: SearchHit) => void, signal: AbortSignal): Promise<void> {
    this.hitCfis = [];
    for await (const result of this.view.search({ query })) {
      if (signal.aborted || result === 'done') break;
      for (const { cfi, excerpt } of result.subitems ?? []) {
        this.hitCfis.push(cfi);
        onHit({
          pre: trimContext(excerpt.pre, 'pre'),
          match: excerpt.match,
          post: trimContext(excerpt.post, 'post'),
          location: result.label ?? '',
          target: cfi,
        });
      }
    }
    void this.refreshMarks();
  }

  async goToHit(hit: SearchHit): Promise<void> {
    this.releaseHold();
    this.jumpTarget = null;
    await this.view.goTo(hit.target as string);
  }

  clearSearch(): void {
    this.view?.clearSearch();
    this.hitCfis = [];
    this.marked = [];
  }

  /** Works out which search matches lie inside the page shown (marks are drawn by foliate's overlayer). */
  private async refreshMarks(): Promise<void> {
    const page = this.range;
    const contents = this.view.renderer.getContents?.()[0];
    if (!page || !contents?.doc || !this.hitCfis.length) {
      this.marked = [];
      return;
    }
    const found: string[] = [];
    for (const cfi of this.hitCfis) {
      try {
        const { index, anchor } = await this.view.resolveNavigation(cfi);
        if (index !== contents.index) continue;
        const hit: Range = anchor(contents.doc);
        const inside =
          page.compareBoundaryPoints(Range.START_TO_START, hit) <= 0 &&
          page.compareBoundaryPoints(Range.END_TO_END, hit) >= 0;
        if (inside) found.push(hit.toString());
      } catch {
        /* a result in another section */
      }
    }
    if (page === this.range) this.marked = found;
  }

  markedText(): string[] {
    return this.marked;
  }

  textBounds() {
    const viewRect = this.container.getBoundingClientRect();
    let left = viewRect.width;
    let right = viewRect.width;
    for (const { doc } of this.view.renderer.getContents()) {
      const f = (doc.defaultView?.frameElement as HTMLElement | null)?.getBoundingClientRect();
      if (!f) continue;
      for (const p of Array.from(doc.querySelectorAll('p')) as HTMLElement[]) {
        const r = p.getBoundingClientRect();
        const x0 = r.left + f.left - viewRect.left;
        const x1 = r.right + f.left - viewRect.left;
        if (r.width === 0 || x0 < -1 || x1 > viewRect.width + 1 || !p.textContent?.trim()) continue;
        left = Math.min(left, x0);
        right = Math.min(right, viewRect.width - x1);
      }
    }
    return { left, right, viewWidth: viewRect.width };
  }
}
