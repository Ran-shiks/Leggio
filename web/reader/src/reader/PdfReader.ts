import { getDocument, GlobalWorkerOptions, TextLayer } from 'pdfjs-dist';
import type { PDFDocumentLoadingTask, PDFDocumentProxy, PDFPageProxy, RenderTask } from 'pdfjs-dist';
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import 'pdfjs-dist/web/pdf_viewer.css';
import { DEFAULT_SETTINGS, type BookInfo, type Locator, type ReaderSettings } from '../host/Host';
import { t } from '../i18n';
import { findMatches } from '../search/excerpt';
import type { BookReader, ReaderPosition, SearchHit, TocItem } from './BookReader';
import { PdfSurface } from '../annotations/PdfSurface';
import type { AnnotationSurface } from '../annotations/types';

GlobalWorkerOptions.workerPort = new Worker(workerUrl, { type: 'module' });

interface Box {
  x: number;
  y: number;
  w: number;
  h: number;
}

interface OutlineNode {
  title: string;
  dest: string | unknown[] | null;
  items: OutlineNode[];
}

const CROP_PADDING = 0.02;

export class PdfReader implements BookReader {
  private doc: PDFDocumentProxy | null = null;
  private loading: PDFDocumentLoadingTask | null = null;
  private container!: HTMLElement;
  private stage!: HTMLElement;
  private page = 1;
  private text = '';
  private renderToken = 0;
  private renderTask: RenderTask | null = null;
  private position: ReaderPosition | null = null;
  private readonly surface = new PdfSurface({
    goToPage: (n) => this.goToPage(n),
    currentPosition: () => this.position?.locator ?? null,
  });
  private listeners: Array<(p: ReaderPosition, initial: boolean) => void> = [];
  private settings: ReaderSettings = DEFAULT_SETTINGS;
  private crops = new Map<number, Box>();
  private outline: Array<{ item: TocItem; page: number }> = [];
  private hasTextCache: boolean | null = null;
  /** US-3.16: set by "Fit width" / "Fit page"; a zoom set by hand afterwards clears it. */
  private fitMode: 'width' | 'page' | null = null;
  private fitSaved = 0;
  private renderedKey = '';
  private rendering = false;
  private seen = { w: 0, h: 0 };

  async open(book: BookInfo, container: HTMLElement, start: Locator | null): Promise<void> {
    this.container = container;
    this.stage = document.createElement('div');
    this.stage.style.cssText = 'position:relative;margin:0 auto;width:fit-content';
    this.stage.dataset.testid = 'pdf-page';
    container.style.cssText += ';overflow:auto';
    container.append(this.stage);
    this.markSettings();
    // The column changes with the window and with the reading width setting: the page follows it.
    new ResizeObserver(() => {
      const { clientWidth: w, clientHeight: h } = container;
      const changed = w !== this.seen.w || (this.fitMode === 'page' && h !== this.seen.h);
      this.seen = { w, h };
      if (changed && this.doc) void this.render(false);
    }).observe(container);
    // Range requests with no read-ahead: only the pages that are shown are fetched.
    this.loading = getDocument({
      url: book.fileUrl,
      rangeChunkSize: 8192,
      disableAutoFetch: true,
      disableStream: true,
    });
    this.doc = await this.loading.promise;
    this.page = this.clamp(start?.pdf?.page ?? 1);
    await this.render(true);
  }

  private get total(): number {
    return this.doc!.numPages;
  }

  private clamp(n: number): number {
    return Math.min(Math.max(1, Math.round(n)), this.total);
  }

  private markSettings(): void {
    (this.container.parentElement ?? this.container).dataset.zoom = String(this.settings.pdfZoomPercent);
    (this.container.parentElement ?? this.container).dataset.crop = String(this.settings.pdfCropMargins);
  }

  /** Bounding box (page units at scale 1) of the drawn content, with a little padding; cached per page. */
  private async cropBox(page: PDFPageProxy, base: { width: number; height: number }): Promise<Box> {
    const cached = this.crops.get(this.page);
    if (cached) return cached;
    const probe = 0.5;
    const viewport = page.getViewport({ scale: probe });
    const canvas = document.createElement('canvas');
    canvas.width = Math.ceil(viewport.width);
    canvas.height = Math.ceil(viewport.height);
    await page.render({ canvas, viewport }).promise;
    const { width, height } = canvas;
    const data = canvas.getContext('2d')!.getImageData(0, 0, width, height).data;
    let minX = width;
    let maxX = -1;
    let minY = height;
    let maxY = -1;
    for (let y = 0; y < height; y++) {
      for (let x = 0; x < width; x++) {
        const i = (y * width + x) * 4;
        if (data[i + 3] > 10 && (data[i] < 200 || data[i + 1] < 200 || data[i + 2] < 200)) {
          if (x < minX) minX = x;
          if (x > maxX) maxX = x;
          if (y < minY) minY = y;
          if (y > maxY) maxY = y;
        }
      }
    }
    let box: Box = { x: 0, y: 0, w: base.width, h: base.height };
    if (maxX >= 0) {
      const padX = ((maxX - minX + 1) / probe) * CROP_PADDING;
      const padY = ((maxY - minY + 1) / probe) * CROP_PADDING;
      const x = Math.max(0, minX / probe - padX);
      const y = Math.max(0, minY / probe - padY);
      box = {
        x,
        y,
        w: Math.min(base.width, (maxX + 1) / probe + padX) - x,
        h: Math.min(base.height, (maxY + 1) / probe + padY) - y,
      };
    }
    this.crops.set(this.page, box);
    return box;
  }

  private async render(initial: boolean): Promise<void> {
    const token = ++this.renderToken;
    const wasRendering = this.rendering;
    if (wasRendering) this.renderTask?.cancel();
    const page = await this.doc!.getPage(this.page);
    if (token !== this.renderToken) return;
    const base = page.getViewport({ scale: 1 });
    const box = this.settings.pdfCropMargins
      ? await this.cropBox(page, base)
      : { x: 0, y: 0, w: base.width, h: base.height };
    if (token !== this.renderToken) return;
    // 100% = the (cropped) page fits the width of the view.
    this.seen = { w: this.container.clientWidth, h: this.container.clientHeight };
    const scale = (this.container.clientWidth / box.w) * (this.zoomFor(box) / 100);
    const viewport = page.getViewport({ scale, offsetX: -box.x * scale, offsetY: -box.y * scale });
    const cssWidth = box.w * scale;
    const cssHeight = box.h * scale;
    const ratio = window.devicePixelRatio || 1;
    // Nothing that shows has changed (same page, size, crop, filter): keep the page, and the highlights on it.
    const key = [this.page, box.x, box.y, cssWidth, cssHeight, ratio, this.settings.theme === 'dark'].join(
      '|',
    );
    if (!initial && !wasRendering && key === this.renderedKey) return;
    this.rendering = true;
    this.stage.querySelector('canvas')?.setAttribute('data-rendered', 'false');

    const canvas = document.createElement('canvas');
    canvas.dataset.testid = 'pdf-page-canvas';
    canvas.dataset.rendered = 'false';
    canvas.width = Math.floor(cssWidth * ratio);
    canvas.height = Math.floor(cssHeight * ratio);
    canvas.style.cssText = `width:${cssWidth}px;height:${cssHeight}px;display:block${
      this.settings.theme === 'dark' ? ';filter:invert(1) hue-rotate(180deg)' : ''
    }`;
    const textDiv = document.createElement('div');
    textDiv.className = 'textLayer';
    textDiv.style.setProperty('--total-scale-factor', String(scale));
    textDiv.style.setProperty('--scale-factor', String(scale));
    textDiv.style.cssText += `;width:${cssWidth}px;height:${cssHeight}px`;

    this.renderTask = page.render({
      canvas,
      viewport,
      transform: ratio === 1 ? undefined : [ratio, 0, 0, ratio, 0, 0],
    });
    try {
      await this.renderTask.promise;
    } catch {
      return; // cancelled by a newer render
    }
    if (token !== this.renderToken) return;
    const textLayer = new TextLayer({
      textContentSource: page.streamTextContent(),
      container: textDiv,
      viewport,
    });
    await textLayer.render();
    if (token !== this.renderToken) return;

    canvas.dataset.rendered = 'true';
    this.stage.replaceChildren(canvas, textDiv);
    this.renderedKey = key;
    this.rendering = false;
    this.text = textDiv.textContent ?? '';
    this.position = {
      locator: {
        v: 1,
        kind: 'position',
        epub: null,
        pdf: { page: this.page },
        progression: (this.page - 1) / this.total,
      },
      progress: { kind: 'pdf', page: this.page, total: this.total },
    };
    this.surface.pageRendered(this.stage, textDiv, this.page, this.total);
    this.listeners.forEach((l) => l(this.position!, initial));
  }

  /** Zoom in percent: the saved one, or the one that fits the width / the whole page. */
  private zoomFor(box: Box): number {
    if (this.fitMode === 'width') return 100;
    if (this.fitMode === 'page') {
      const heightAt100 = (this.container.clientWidth / box.w) * box.h;
      return (this.container.clientHeight / heightAt100) * 100;
    }
    return this.settings.pdfZoomPercent;
  }

  async fit(mode: 'width' | 'page'): Promise<number> {
    const page = await this.doc!.getPage(this.page);
    const base = page.getViewport({ scale: 1 });
    const box = this.settings.pdfCropMargins
      ? await this.cropBox(page, base)
      : { x: 0, y: 0, w: base.width, h: base.height };
    this.fitMode = mode;
    this.fitSaved = Math.max(10, Math.floor(this.zoomFor(box)));
    return this.fitSaved;
  }

  async goToPage(n: number): Promise<void> {
    const page = this.clamp(n);
    if (page === this.page && this.position) return;
    this.page = page;
    await this.render(false);
  }
  next() {
    return this.goToPage(this.page + 1);
  }
  prev() {
    return this.goToPage(this.page - 1);
  }
  goToFraction(fraction: number) {
    return this.goToPage(Math.floor(fraction * this.total) + 1);
  }
  visibleText() {
    return this.text;
  }
  current() {
    return this.position;
  }
  onPosition(l: (p: ReaderPosition, initial: boolean) => void) {
    this.listeners.push(l);
  }
  onKey() {
    // PDF pages are in the main document: the controller's own key handler covers them.
  }
  onDocument() {
    // PDF pages are in the main document.
  }
  annotationSurface(): AnnotationSurface {
    return this.surface;
  }
  close() {
    this.renderTask?.cancel();
    void this.loading?.destroy();
    this.stage.remove();
  }

  async applySettings(settings: ReaderSettings): Promise<void> {
    this.settings = settings;
    if (this.fitMode && settings.pdfZoomPercent !== this.fitSaved) this.fitMode = null;
    if (!this.doc) return;
    this.markSettings();
    await this.render(false);
  }

  async toc(): Promise<TocItem[]> {
    const raw = ((await this.doc!.getOutline()) ?? []) as OutlineNode[];
    const flat: Array<{ item: TocItem; page: number }> = [];
    const walk = async (nodes: OutlineNode[], prefix: string): Promise<TocItem[]> =>
      Promise.all(
        nodes.map(async (node, i) => {
          const id = `${prefix}${i}`;
          const item: TocItem = { id, label: node.title.trim(), children: [] };
          const entry = { item, page: await this.pageOf(node.dest) };
          flat.push(entry);
          item.children = await walk(node.items ?? [], `${id}.`);
          return item;
        }),
      );
    const tree = await walk(raw, '');
    this.outline = flat.sort((a, b) => a.item.id.localeCompare(b.item.id, undefined, { numeric: true }));
    return tree;
  }

  private async pageOf(dest: OutlineNode['dest']): Promise<number> {
    try {
      const explicit = typeof dest === 'string' ? await this.doc!.getDestination(dest) : dest;
      const ref = explicit?.[0];
      if (ref === undefined || ref === null) return 1;
      return typeof ref === 'object' ? (await this.doc!.getPageIndex(ref as never)) + 1 : Number(ref) + 1;
    } catch {
      return 1;
    }
  }

  async goToTocItem(id: string): Promise<void> {
    const entry = this.outline.find((e) => e.item.id === id);
    if (entry) await this.goToPage(entry.page);
  }

  currentTocId(): string | null {
    let found: string | null = null;
    let best = 0;
    for (const { item, page } of this.outline) {
      if (page <= this.page && page >= best) {
        best = page;
        found = item.id;
      }
    }
    return found;
  }

  async canSearch(): Promise<boolean> {
    if (this.hasTextCache !== null) return this.hasTextCache;
    for (let n = 1; n <= this.total; n++) {
      const content = await (await this.doc!.getPage(n)).getTextContent();
      if (content.items.some((i) => 'str' in i && i.str.trim())) return (this.hasTextCache = true);
    }
    return (this.hasTextCache = false);
  }

  async search(query: string, onHit: (hit: SearchHit) => void, signal: AbortSignal): Promise<void> {
    const batch = 8;
    for (let from = 1; from <= this.total && !signal.aborted; from += batch) {
      const pages = Array.from({ length: Math.min(batch, this.total - from + 1) }, (_, i) => from + i);
      const texts = await Promise.all(
        pages.map(async (n) => {
          const content = await (await this.doc!.getPage(n)).getTextContent();
          return content.items.map((i) => ('str' in i ? i.str + (i.hasEOL ? ' ' : '') : '')).join('');
        }),
      );
      pages.forEach((page, i) => {
        for (const m of findMatches(texts[i], query)) {
          if (!signal.aborted) onHit({ ...m, location: t('search.page', { page }), target: page });
        }
      });
    }
  }

  async goToHit(hit: SearchHit): Promise<void> {
    await this.goToPage(hit.target as number);
  }

  clearSearch(): void {
    /* matches are not drawn on PDF pages */
  }

  markedText(): string[] {
    return [];
  }

  textBounds() {
    const view = this.container.getBoundingClientRect();
    const r = this.stage.getBoundingClientRect();
    return { left: r.left - view.left, right: view.right - r.right, viewWidth: view.width };
  }

  minutesLeft(): number | null {
    return null;
  }
}
