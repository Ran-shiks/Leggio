import type { Annotation, BookInfo, Host, Locator, ReaderSettings, ReadingState } from './Host';

/** What Kotlin injects with `addJavascriptInterface(..., "AndroidBridge")`. See PROTOCOL.md. */
export interface AndroidBridgeApi {
  postMessage(json: string): void;
}

interface Reply {
  id: number;
  ok: boolean;
  payload: unknown;
}

declare global {
  interface Window {
    AndroidBridge?: AndroidBridgeApi;
    /** Kotlin calls this with the JSON reply of each request. */
    __leggioAndroidReceive?: (json: string) => void;
  }
}

const REQUEST_TIMEOUT_MS = 15_000;

/** Host used inside the app's WebView: request/reply messages over `window.AndroidBridge`. */
export class AndroidHost implements Host {
  private nextId = 1;
  private pending = new Map<number, { resolve: (p: unknown) => void; reject: (e: Error) => void }>();

  constructor(private readonly bridge: AndroidBridgeApi) {
    window.__leggioAndroidReceive = (json) => this.receive(json);
  }

  getBook(bookId: string): Promise<BookInfo> {
    return this.request('book.get', { bookId }) as Promise<BookInfo>;
  }

  getState(bookId: string): Promise<ReadingState | null> {
    return this.request('state.get', { bookId }) as Promise<ReadingState | null>;
  }

  async saveState(bookId: string, locator: Locator, progression: number): Promise<void> {
    await this.request('state.save', { bookId, locator, progression });
  }

  async listAnnotations(bookId: string): Promise<Annotation[]> {
    return ((await this.request('annotation.list', { bookId })) as Annotation[] | null) ?? [];
  }

  upsertAnnotation(annotation: Annotation): Promise<Annotation> {
    return this.request('annotation.upsert', { annotation }) as Promise<Annotation>;
  }

  async deleteAnnotation(annotationId: string): Promise<void> {
    await this.request('annotation.delete', { annotationId });
  }

  async getColors(): Promise<Record<number, string>> {
    const raw = (await this.request('colors.get', {})) as Record<string, string>;
    return Object.fromEntries(Object.entries(raw).map(([k, v]) => [Number(k), v]));
  }

  async getSettings(): Promise<ReaderSettings | null> {
    return ((await this.request('settings.get', {})) as ReaderSettings | null) ?? null;
  }

  async saveSettings(settings: ReaderSettings): Promise<void> {
    await this.request('settings.save', { settings });
  }

  private request(type: string, payload: unknown): Promise<unknown> {
    const id = this.nextId++;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        reject(new Error(`${type} timed out`));
      }, REQUEST_TIMEOUT_MS);
      this.pending.set(id, {
        resolve: (p) => (clearTimeout(timer), resolve(p)),
        reject: (e) => (clearTimeout(timer), reject(e)),
      });
      this.bridge.postMessage(JSON.stringify({ id, type, payload }));
    });
  }

  private receive(json: string): void {
    let reply: Reply;
    try {
      reply = JSON.parse(json) as Reply;
    } catch {
      return;
    }
    const waiting = this.pending.get(reply.id);
    if (!waiting) return;
    this.pending.delete(reply.id);
    if (reply.ok) waiting.resolve(reply.payload);
    else
      waiting.reject(
        new Error(String((reply.payload as { message?: string } | null)?.message ?? 'host error')),
      );
  }
}
