import type { Annotation, Host } from '../host/Host';

export function newId(): string {
  const c = globalThis.crypto;
  if (c?.randomUUID) return c.randomUUID();
  const b = c.getRandomValues(new Uint8Array(16));
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  const h = [...b].map((x) => x.toString(16).padStart(2, '0')).join('');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
}

/** The live annotations of one book, kept in step with the host. */
export class AnnotationStore {
  list: Annotation[] = [];
  colours: Record<number, string> = {};
  private listeners: Array<() => void> = [];

  constructor(
    private readonly host: Host,
    readonly bookId: string,
  ) {}

  onChange(l: () => void): void {
    this.listeners.push(l);
  }

  private changed(): void {
    this.listeners.forEach((l) => l());
  }

  async load(): Promise<void> {
    const [list, colours] = await Promise.all([
      this.host.listAnnotations(this.bookId),
      this.host.getColors(),
    ]);
    this.list = list.filter((a) => a.deletedAt === null && (!a.readOnly || a.kind === 'highlight'));
    this.colours = Object.fromEntries(Object.entries(colours).map(([k, v]) => [Number(k), v]));
    this.changed();
  }

  create(fields: Pick<Annotation, 'kind' | 'color' | 'locator' | 'quote' | 'note'>): Promise<Annotation> {
    const now = Date.now();
    return this.upsert({
      id: newId(),
      bookId: this.bookId,
      ...fields,
      createdAt: now,
      updatedAt: now,
      deletedAt: null,
    });
  }

  async upsert(annotation: Annotation): Promise<Annotation> {
    const stored = await this.host.upsertAnnotation(annotation);
    this.list = [...this.list.filter((a) => a.id !== stored.id), stored];
    this.changed();
    return stored;
  }

  /** A change made elsewhere (another device, the phone): `annotation.changed` of this book. */
  receive(annotation: Annotation): void {
    if (annotation.bookId !== this.bookId) return;
    if (annotation.deletedAt !== null) return this.drop(annotation.id, annotation.bookId);
    const have = this.list.find((a) => a.id === annotation.id);
    if (have && have.updatedAt >= annotation.updatedAt) return;
    this.list = [...this.list.filter((a) => a.id !== annotation.id), annotation];
    this.changed();
  }

  /** `annotation.deleted` of this book. */
  drop(id: string, bookId: string): void {
    if (bookId !== this.bookId || !this.list.some((a) => a.id === id)) return;
    this.list = this.list.filter((a) => a.id !== id);
    this.changed();
  }

  async remove(id: string): Promise<void> {
    await this.host.deleteAnnotation(id);
    this.list = this.list.filter((a) => a.id !== id);
    this.changed();
  }
}
