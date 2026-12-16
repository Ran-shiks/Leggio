import type { Annotation, BookInfo, Host, Locator, ReaderSettings, ReadingState } from './Host';

export interface HostCall {
  type:
    | 'book.get'
    | 'state.get'
    | 'state.save'
    | 'annotation.list'
    | 'annotation.upsert'
    | 'annotation.delete'
    | 'colors.get'
    | 'settings.get'
    | 'settings.save';
  payload: unknown;
  at: number;
}

/** In-memory Host for `@web` tests. Records every call so scenarios can assert what the host received. */
export class TestHost implements Host {
  readonly calls: HostCall[] = [];
  private books = new Map<string, BookInfo>();
  private states = new Map<string, ReadingState>();
  private annotations = new Map<string, Annotation>();
  private colors: Record<number, string> = { 1: 'Yellow', 2: 'Green', 3: 'Blue', 4: 'Pink', 5: 'Orange' };
  private settings: ReaderSettings | null = null;
  private nextId = 1;

  addBook(book: BookInfo): void {
    this.books.set(book.id, book);
  }

  setState(state: ReadingState): void {
    this.states.set(state.bookId, state);
  }

  async getBook(bookId: string): Promise<BookInfo> {
    this.record('book.get', { bookId });
    const book = this.books.get(bookId);
    if (!book) throw new Error(`unknown book ${bookId}`);
    return book;
  }

  async getState(bookId: string): Promise<ReadingState | null> {
    this.record('state.get', { bookId });
    return this.states.get(bookId) ?? null;
  }

  async saveState(bookId: string, locator: Locator, progression: number): Promise<void> {
    this.record('state.save', { bookId, locator, progression });
    const previous = this.states.get(bookId);
    this.states.set(bookId, { bookId, locator, progression, status: previous?.status ?? 'reading' });
  }

  /** Test setup: pre-existing annotations (including deleted ones), colour names, saved settings. */
  seedAnnotations(list: Annotation[]): void {
    for (const a of list) this.annotations.set(a.id, a);
  }

  setColors(colors: Record<number, string>): void {
    this.colors = colors;
  }

  setSettings(settings: ReaderSettings | null): void {
    this.settings = settings;
  }

  /** Test assertions: every stored annotation of a book, deleted ones included. */
  storedAnnotations(bookId: string): Annotation[] {
    return [...this.annotations.values()].filter((a) => a.bookId === bookId);
  }

  async listAnnotations(bookId: string): Promise<Annotation[]> {
    this.record('annotation.list', { bookId });
    return this.storedAnnotations(bookId).filter((a) => a.deletedAt === null);
  }

  async upsertAnnotation(annotation: Annotation): Promise<Annotation> {
    this.record('annotation.upsert', { annotation });
    const now = Date.now();
    const previous = annotation.id ? this.annotations.get(annotation.id) : undefined;
    const stored: Annotation = {
      ...annotation,
      id: annotation.id || `test-annotation-${this.nextId++}`,
      createdAt: previous?.createdAt ?? now,
      updatedAt: now,
    };
    this.annotations.set(stored.id, stored);
    return stored;
  }

  async deleteAnnotation(annotationId: string): Promise<void> {
    this.record('annotation.delete', { annotationId });
    const existing = this.annotations.get(annotationId);
    if (existing) this.annotations.set(annotationId, { ...existing, deletedAt: Date.now() });
  }

  async getColors(): Promise<Record<number, string>> {
    this.record('colors.get', {});
    return this.colors;
  }

  async getSettings(): Promise<ReaderSettings | null> {
    this.record('settings.get', {});
    return this.settings;
  }

  async saveSettings(settings: ReaderSettings): Promise<void> {
    this.record('settings.save', { settings });
    this.settings = settings;
  }

  private record(type: HostCall['type'], payload: unknown): void {
    this.calls.push({ type, payload, at: Date.now() });
  }
}
