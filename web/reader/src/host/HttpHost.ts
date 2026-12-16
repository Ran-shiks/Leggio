import type { Annotation, BookInfo, Host, HostEvent, Locator, ReaderSettings, ReadingState } from './Host';

interface BookDto {
  id: string;
  format: 'epub' | 'pdf';
  title: string;
  author: string;
  fileUrl: string;
  hasText: boolean | null;
}

interface StateDto {
  bookId: string;
  locator: Locator | null;
  progression: number;
  status: ReadingState['status'];
}

const HEARTBEAT_MS = 30_000;
const MAX_PAUSE_MS = 15_000;

/**
 * Host used in the PC browser: the HTTP API and the event WebSocket of the phone's server
 * (DESIGN.md "API HTTP del server", "Eventi in tempo reale"; JSON field names in the design notes).
 *
 * Requests carry the HttpOnly `leggio_session` cookie (`credentials: 'same-origin'`). A 401 means the session is gone:
 * the host emits `{ name: 'unauthorized' }`; the pages react to it.
 * `connection` events (`{ online: boolean }`) are emitted only by this host, on WebSocket open and close;
 * the socket reconnects with a growing pause until `session.revoked` or `server.stopping` arrives.
 */
export class HttpHost implements Host {
  private readonly listeners = new Set<(event: HostEvent) => void>();
  private socket: WebSocket | null = null;
  private heartbeat: ReturnType<typeof setInterval> | undefined;
  private retry: ReturnType<typeof setTimeout> | undefined;
  private pause = 1000;
  private wanted = false;
  private openBookId: string | null = null;
  /** Ids the server knows (listed or saved here, or announced by an event): they are updated with PATCH. */
  private readonly known = new Set<string>();

  constructor(
    /** Origin of the server, e.g. `http://192.168.1.23:8080`. Default: the page's own origin. */
    readonly baseUrl: string = location.origin,
  ) {}

  /** Opens the WebSocket `/api/v1/events` and starts the 30 s heartbeat (with `bookId` when a book is open). */
  connect(): void {
    this.wanted = true;
    if (this.socket) return;
    const url = new URL('/api/v1/events', this.baseUrl);
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
    const ws = new WebSocket(url);
    this.socket = ws;
    ws.onopen = () => {
      this.pause = 1000;
      // Measure the clock offset at once, before any queued change is sent.
      ws.send(JSON.stringify({ type: 'heartbeat', bookId: this.openBookId, clientTime: Date.now() }));
      this.emit({ name: 'connection', payload: { online: true } });
    };
    ws.onmessage = (message) => this.receive(String(message.data));
    ws.onclose = () => {
      clearInterval(this.heartbeat);
      if (this.socket === ws) this.socket = null;
      this.emit({ name: 'connection', payload: { online: false } });
      if (!this.wanted) return;
      this.retry = setTimeout(() => this.connect(), this.pause);
      this.pause = Math.min(this.pause * 2, MAX_PAUSE_MS);
    };
    clearInterval(this.heartbeat);
    this.heartbeat = setInterval(() => {
      if (ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify({ type: 'heartbeat', bookId: this.openBookId, clientTime: Date.now() }));
      }
    }, HEARTBEAT_MS);
  }

  /** Stops the heartbeat and closes the socket. */
  disconnect(): void {
    this.wanted = false;
    clearTimeout(this.retry);
    clearInterval(this.heartbeat);
    this.socket?.close();
  }

  subscribe(listener: (event: HostEvent) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private receive(text: string): void {
    let frame: { type?: string; name?: string; payload?: unknown };
    try {
      frame = JSON.parse(text);
    } catch {
      return;
    }
    if (frame.type !== 'event' || !frame.name) return;
    // An idle warning (T5) is only a warning: the socket stays wanted until it really closes.
    const idleWarning =
      frame.name === 'server.stopping' &&
      (frame.payload as { reason?: string; inSeconds?: number } | null)?.reason === 'idle' &&
      ((frame.payload as { inSeconds?: number }).inSeconds ?? 0) > 0;
    if (frame.name === 'session.revoked' || (frame.name === 'server.stopping' && !idleWarning))
      this.wanted = false;
    if (frame.name === 'annotation.changed') this.known.add((frame.payload as Annotation).id);
    this.emit({ name: frame.name, payload: frame.payload });
  }

  private async call(method: string, path: string, body?: unknown): Promise<Response> {
    const res = await fetch(new URL(`/api/v1${path}`, this.baseUrl), {
      method,
      credentials: 'same-origin',
      headers: body === undefined ? {} : { 'content-type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (res.status === 401) this.emit({ name: 'unauthorized', payload: null });
    if (!res.ok) throw new Error(`${method} ${path}: HTTP ${res.status}`);
    return res;
  }

  private async json<T>(method: string, path: string, body?: unknown): Promise<T> {
    return (await (await this.call(method, path, body)).json()) as T;
  }

  /** `GET /books/{id}`: BookDto -> BookInfo (`fileUrl` is already a path on this origin, so ranges work). */
  async getBook(bookId: string): Promise<BookInfo> {
    const dto = await this.json<BookDto>('GET', `/books/${encodeURIComponent(bookId)}`);
    this.openBookId = dto.id;
    return {
      id: dto.id,
      format: dto.format,
      title: dto.title,
      author: dto.author,
      fileUrl: new URL(dto.fileUrl, this.baseUrl).toString(),
      hasText: dto.hasText,
    };
  }

  /** `GET /books/{id}/state` */
  async getState(bookId: string): Promise<ReadingState | null> {
    const dto = await this.json<StateDto>('GET', `/books/${encodeURIComponent(bookId)}/state`);
    if (!dto.locator || !('v' in dto.locator)) return null;
    return { bookId, locator: dto.locator, progression: dto.progression, status: dto.status };
  }

  /** `PUT /books/{id}/state` */
  async saveState(bookId: string, locator: Locator, progression: number): Promise<void> {
    await this.call('PUT', `/books/${encodeURIComponent(bookId)}/state`, { locator, progression });
  }

  /** `GET /books/{id}/annotations` */
  async listAnnotations(bookId: string): Promise<Annotation[]> {
    const list = await this.json<Annotation[]>('GET', `/books/${encodeURIComponent(bookId)}/annotations`);
    list.forEach((a) => this.known.add(a.id));
    return list;
  }

  /** `POST /annotations` (blank or unknown id) or `PATCH /annotations/{id}` */
  async upsertAnnotation(annotation: Annotation): Promise<Annotation> {
    const update = !!annotation.id && this.known.has(annotation.id);
    const stored = update
      ? await this.json<Annotation>('PATCH', `/annotations/${encodeURIComponent(annotation.id)}`, annotation)
      : await this.json<Annotation>('POST', '/annotations', annotation);
    this.known.add(stored.id);
    return stored;
  }

  /** `DELETE /annotations/{id}` */
  async deleteAnnotation(annotationId: string): Promise<void> {
    await this.call('DELETE', `/annotations/${encodeURIComponent(annotationId)}`);
    this.known.delete(annotationId);
  }

  /** `GET /color-labels` */
  async getColors(): Promise<Record<number, string>> {
    const { colors } = await this.json<{ colors: Record<string, string> }>('GET', '/color-labels');
    return Object.fromEntries(Object.entries(colors).map(([k, v]) => [Number(k), v]));
  }

  /** `GET /settings/reader` */
  async getSettings(): Promise<ReaderSettings | null> {
    const { settings } = await this.json<{ settings: ReaderSettings | null }>('GET', '/settings/reader');
    return settings && Object.keys(settings).length ? settings : null;
  }

  /** `PUT /settings/reader` */
  async saveSettings(settings: ReaderSettings): Promise<void> {
    await this.call('PUT', '/settings/reader', { settings });
  }

  protected emit(event: HostEvent): void {
    this.listeners.forEach((l) => l(event));
  }
}
