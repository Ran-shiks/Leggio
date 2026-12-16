import type {
  Annotation,
  BookInfo,
  Host,
  HostEvent,
  Locator,
  ReaderSettings,
  ReadingState,
} from '../host/Host';
import type { OfflineQueue } from './queue';
import { isUnreachable, type SyncClient } from './SyncClient';
import type { AnnotationDeletePayload, QueuedOp, StatePayload } from './types';

/**
 * Wraps the `HttpHost` of the PC browser (US-5.01). Reads go to the inner host; when a read fails because the server
 * is unreachable it answers from what the page already loaded (the open book stays readable). Writes (`saveState`,
 * `upsertAnnotation`, `deleteAnnotation`) try the inner host first; when it fails with a network error or 503 they are
 * put in the [OfflineQueue] (new UUID `opId`, `clientUpdatedAt = Date.now()`) and resolve as if they succeeded, so the
 * highlight stays on the page. While changes wait, new writes queue behind them (order is kept). Everything else is
 * passed through. Created by `hostFactory` for `HttpHost` only.
 */
export class OfflineHost implements Host {
  private readonly listeners = new Set<(event: HostEvent) => void>();
  private readonly books = new Map<string, BookInfo>();
  private readonly states = new Map<string, ReadingState | null>();
  private readonly lists = new Map<string, Annotation[]>();
  private readonly bookOf = new Map<string, string>();
  private colors: Record<number, string> | null = null;
  private settings: ReaderSettings | null | undefined;
  private chain: Promise<unknown> = Promise.resolve();

  constructor(
    readonly inner: Host,
    readonly queue: OfflineQueue,
    readonly sync: SyncClient,
  ) {
    inner.subscribe?.((event) => {
      if (event.name === 'connection') {
        sync.setReachable((event.payload as { online: boolean }).online);
      }
      this.emit(event);
    });
    sync.onUnauthorized = () => this.emit({ name: 'unauthorized', payload: null });
    sync.onSynced = () => {
      for (const bookId of this.lists.keys()) void this.inner.listAnnotations(bookId).catch(() => undefined);
    };
  }

  private emit(event: HostEvent): void {
    this.listeners.forEach((l) => l(event));
  }

  subscribe(listener: (event: HostEvent) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  /** Reads: inner host first, the last known answer when the phone is away. */
  private async read<T>(
    inner: () => Promise<T>,
    cached: () => T | undefined,
    keep: (value: T) => void,
  ): Promise<T> {
    try {
      const value = await inner();
      keep(value);
      return value;
    } catch (error) {
      const have = cached();
      if (isUnreachable(error) && have !== undefined) {
        this.sync.setReachable(false);
        return have;
      }
      throw error;
    }
  }

  getBook(bookId: string): Promise<BookInfo> {
    return this.read(
      () => this.inner.getBook(bookId),
      () => this.books.get(bookId),
      (v) => this.books.set(bookId, v),
    );
  }

  /** The last position the user reached, also when it still waits in the queue (a reopened tab continues from it). */
  async getState(bookId: string): Promise<ReadingState | null> {
    const state = await this.read(
      () => this.inner.getState(bookId),
      () => this.states.get(bookId),
      (v) => this.states.set(bookId, v),
    );
    const waiting = await this.waitingState(bookId);
    if (!waiting) return state;
    return {
      status: 'reading',
      ...state,
      bookId,
      locator: waiting.locator,
      progression: waiting.progression,
    };
  }

  private async waitingState(bookId: string): Promise<StatePayload | null> {
    const ops = (await this.queue.all()).filter(
      (o) => o.type === 'state.put' && (o.payload as StatePayload).bookId === bookId,
    );
    return ops.length ? (ops[ops.length - 1].payload as StatePayload) : null;
  }

  listAnnotations(bookId: string): Promise<Annotation[]> {
    return this.read(
      () => this.inner.listAnnotations(bookId),
      () => this.lists.get(bookId),
      (v) => {
        this.lists.set(bookId, v);
        v.forEach((a) => this.bookOf.set(a.id, a.bookId));
      },
    );
  }

  getColors(): Promise<Record<number, string>> {
    return this.read(
      () => this.inner.getColors(),
      () => this.colors ?? undefined,
      (v) => (this.colors = v),
    );
  }

  getSettings(): Promise<ReaderSettings | null> {
    return this.read(
      () => this.inner.getSettings(),
      () => this.settings,
      (v) => (this.settings = v),
    );
  }

  saveSettings(settings: ReaderSettings): Promise<void> {
    this.settings = settings;
    return this.inner.saveSettings(settings);
  }

  /** Writes are serialised so queued order matches the order of the user's actions. */
  private write<T>(job: () => Promise<T>): Promise<T> {
    const next = this.chain.then(job, job);
    this.chain = next.catch(() => undefined);
    return next;
  }

  private async mustQueue(): Promise<boolean> {
    return this.sync.state === 'offline' || (await this.queue.count()) > 0;
  }

  private async enqueue(op: Omit<QueuedOp, 'opId' | 'clientUpdatedAt'>, replace: (old: QueuedOp) => boolean) {
    await this.queue.replace({ ...op, opId: crypto.randomUUID(), clientUpdatedAt: Date.now() }, replace);
    this.sync.queued();
    if (this.sync.state !== 'offline') void this.sync.flush();
  }

  private async attempt<T>(send: () => Promise<T>, queueIt: () => Promise<T>): Promise<T> {
    if (await this.mustQueue()) return queueIt();
    try {
      return await send();
    } catch (error) {
      if (!isUnreachable(error)) throw error;
      this.sync.setReachable(false);
      return queueIt();
    }
  }

  saveState(bookId: string, locator: Locator, progression: number): Promise<void> {
    return this.write(() =>
      this.attempt(
        () => this.inner.saveState(bookId, locator, progression),
        async () => {
          // Opening the book reports the position it restored: when that is what already waits, keep the queued change.
          const waiting = await this.waitingState(bookId);
          if (waiting && JSON.stringify(waiting.locator) === JSON.stringify(locator)) return;
          await this.enqueue(
            { type: 'state.put', payload: { bookId, locator, progression } satisfies StatePayload },
            (o) => o.type === 'state.put' && (o.payload as StatePayload).bookId === bookId,
          );
        },
      ),
    );
  }

  upsertAnnotation(annotation: Annotation): Promise<Annotation> {
    return this.write(() => {
      const stamped: Annotation = { ...annotation, id: annotation.id || crypto.randomUUID() };
      this.bookOf.set(stamped.id, stamped.bookId);
      return this.attempt(
        () => this.inner.upsertAnnotation(stamped),
        async () => {
          const saved = { ...stamped, updatedAt: Date.now() };
          await this.enqueue(
            { type: 'annotation.upsert', payload: saved },
            (o) => o.type === 'annotation.upsert' && (o.payload as Annotation).id === saved.id,
          );
          return saved;
        },
      );
    });
  }

  deleteAnnotation(annotationId: string): Promise<void> {
    return this.write(() => {
      const bookId = this.bookOf.get(annotationId) ?? '';
      return this.attempt(
        () => this.inner.deleteAnnotation(annotationId),
        () =>
          this.enqueue(
            {
              type: 'annotation.delete',
              payload: { id: annotationId, bookId } satisfies AnnotationDeletePayload,
            },
            (o) => o.type === 'annotation.upsert' && (o.payload as Annotation).id === annotationId,
          ),
      );
    });
  }
}
