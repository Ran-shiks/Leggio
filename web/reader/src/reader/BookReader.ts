import type { BookInfo, Locator, ReaderSettings } from '../host/Host';
import type { AnnotationSurface } from '../annotations/types';

/** What the progress text shows; the controller turns it into words with the translation file. */
export type Progress =
  { kind: 'epub'; percent: number; chapter: string | null } | { kind: 'pdf'; page: number; total: number };

export interface ReaderPosition {
  locator: Locator;
  progress: Progress;
}

/** One entry of the table of contents (EPUB navigation tree or PDF outline). */
export interface TocItem {
  id: string;
  label: string;
  children: TocItem[];
}

/** One search match: the words around it and where it is. */
export interface SearchHit {
  pre: string;
  match: string;
  post: string;
  /** Chapter title (EPUB) or "Page N" (PDF). */
  location: string;
  /** Opaque target for `goToHit`. */
  target: unknown;
}

/** Common face of the EPUB and PDF readers: page turning, jumping, current position. */
export interface BookReader {
  open(book: BookInfo, container: HTMLElement, start: Locator | null): Promise<void>;
  next(): Promise<void>;
  prev(): Promise<void>;
  goToFraction(fraction: number): Promise<void>;
  goToPage(page: number): Promise<void>;
  visibleText(): string;
  current(): ReaderPosition | null;
  /** Called on every position change; `initial` is true for the position shown right after open. */
  onPosition(listener: (position: ReaderPosition, initial: boolean) => void): void;
  /** Called for key presses inside the book content (iframes do not bubble to the page). */
  onKey(listener: (event: KeyboardEvent) => void): void;
  /** Called with each book document as it loads (EPUB sections live in iframes; PDF has none). */
  onDocument(listener: (doc: Document) => void): void;
  /** Highlights, notes and bookmarks are drawn and anchored through this (src/annotations). */
  annotationSurface(): AnnotationSurface;
  close(): void;
  /** Applies reading settings (before `open` they are only stored); keeps the reading position. */
  applySettings(settings: ReaderSettings): Promise<void>;
  toc(): Promise<TocItem[]>;
  goToTocItem(id: string): Promise<void>;
  /** Id of the contents entry holding the current position, null if none. */
  currentTocId(): string | null;
  /** False when the book has no text to search (a PDF of scanned images). */
  canSearch(): Promise<boolean>;
  search(query: string, onHit: (hit: SearchHit) => void, signal: AbortSignal): Promise<void>;
  goToHit(hit: SearchHit): Promise<void>;
  clearSearch(): void;
  /** Texts drawn as search marks on the page shown (test hook). */
  markedText(): string[];
  /** Distance of the text column from the left/right edge of the view (test hook). */
  textBounds(): { left: number; right: number; viewWidth: number };
  /** PDF: fits the page to the column width or to the whole viewport; resolves to the zoom (percent) to save. */
  fit?(mode: 'width' | 'page'): Promise<number>;
  /** Minutes left in the chapter, null when not applicable (PDF). */
  minutesLeft(): number | null;
}
