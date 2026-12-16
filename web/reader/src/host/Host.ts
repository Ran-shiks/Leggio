/** Contract: messages between the web reader and its host (DESIGN.md, "Interfaccia tra lettore web e host"). */

export type BookFormat = 'epub' | 'pdf';

export interface BookInfo {
  id: string;
  format: BookFormat;
  title: string;
  author: string;
  /** Where the reader fetches the file from (range requests supported). */
  fileUrl: string;
  hasText: boolean | null;
}

/** JSON locator, DESIGN.md "Formato del locator". Created and read only by the reader. */
export interface Locator {
  v: 1;
  kind: 'position' | 'range';
  epub: { cfi: string } | null;
  pdf: { page: number; start?: number; end?: number } | null;
  progression: number;
  chapter?: string;
  quote?: { exact: string; prefix: string; suffix: string };
}

export type ReadingStatus = 'to_read' | 'reading' | 'finished';

export interface ReadingState {
  bookId: string;
  locator: Locator | null;
  progression: number;
  status: ReadingStatus;
}

export type AnnotationKind = 'highlight' | 'bookmark';

/** Same JSON as the API (DESIGN.md, table `annotation`). Deletion is logical: `deletedAt` is set. */
export interface Annotation {
  id: string;
  bookId: string;
  kind: AnnotationKind;
  /** 1..5, highlights only. */
  color: number | null;
  locator: Locator;
  quote: string | null;
  note: string | null;
  createdAt: number;
  updatedAt: number;
  deletedAt: number | null;
  /** Set by the host for annotations of other profiles shown read-only (T4). */
  readOnly?: boolean;
  /** T4: owner of a guest's annotation shown to the admin (set together with `readOnly`). */
  profileId?: string;
  profileName?: string;
}

/** Reading settings of one device (`device.settings_json`). */
export interface ReaderSettings {
  theme: 'light' | 'dark' | 'sepia';
  fontFamily: 'serif' | 'sans';
  /** 100 = normal. */
  fontSizePercent: number;
  lineSpacing: number;
  margins: 'narrow' | 'normal' | 'wide';
  scrollMode: 'pages' | 'continuous';
  /** PDF only. */
  pdfZoomPercent: number;
  pdfCropMargins: boolean;
}

export const DEFAULT_SETTINGS: ReaderSettings = {
  theme: 'light',
  fontFamily: 'serif',
  fontSizePercent: 100,
  lineSpacing: 1.4,
  margins: 'normal',
  scrollMode: 'pages',
  pdfZoomPercent: 100,
  pdfCropMargins: false,
};

/** An event pushed to the reader (`annotation.changed`, `state.changed`, `connection`, ...). Payloads are the API's JSON. */
export interface HostEvent {
  name: string;
  payload: unknown;
}

export interface Host {
  /** Events from the host (HttpHost only, T3). Returns the unsubscribe function. */
  subscribe?(listener: (event: HostEvent) => void): () => void;
  /** `book.get` */
  getBook(bookId: string): Promise<BookInfo>;
  /** `state.get` */
  getState(bookId: string): Promise<ReadingState | null>;
  /** `state.save` */
  saveState(bookId: string, locator: Locator, progression: number): Promise<void>;
  /** `annotation.list`: annotations of the profile for the book, not deleted. */
  listAnnotations(bookId: string): Promise<Annotation[]>;
  /** `annotation.upsert`: create (new id) or update; returns the stored annotation. */
  upsertAnnotation(annotation: Annotation): Promise<Annotation>;
  /** `annotation.delete`: logical deletion. */
  deleteAnnotation(annotationId: string): Promise<void>;
  /** `colors.get`: names of the colours 1..5. */
  getColors(): Promise<Record<number, string>>;
  /** `settings.get`: null if the device never saved settings. */
  getSettings(): Promise<ReaderSettings | null>;
  /** `settings.save` */
  saveSettings(settings: ReaderSettings): Promise<void>;
}
