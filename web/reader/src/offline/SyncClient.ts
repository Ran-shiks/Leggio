import type { OfflineQueue } from './queue';
import type { SyncResponse, SyncState } from './types';

const PROBE_MS = 2000;
/** The server answers 400 above this many ops per request. */
const MAX_BATCH = 500;

/** True for what means "the phone is not reachable": a network error (TypeError of fetch) or a 502/503/504 answer. */
export function isUnreachable(error: unknown): boolean {
  if (error instanceof TypeError) return true;
  return error instanceof Error && /HTTP (502|503|504)\b/.test(error.message);
}

/**
 * Sends the queue with ONE `POST /api/v1/sync` for all waiting changes (US-5.01 "sent in one sync request"), removes the
 * answered ones, and reports the state to the page.
 *
 * - `flush()` runs when the page starts (a tab reopened with changes waiting), when the connection comes back
 *   (`setReachable(true)`, called on the socket `connection` event or by the probe that runs while offline).
 * - A network error or 503 leaves the queue as it is and the state `offline`.
 * - 401 calls `onUnauthorized` and stops. Other 4xx/5xx: state `error`, queue kept.
 * - After success, state `synced` (the banner disappears), then `onSynced` runs (the reader refreshes what it knows).
 */
export class SyncClient {
  private reachable = true;
  private syncing = false;
  private last: 'none' | 'synced' | 'error' = 'none';
  private running: Promise<SyncResponse | null> | null = null;
  private rerun = false;
  private probe: ReturnType<typeof setInterval> | undefined;
  private readonly listeners = new Set<(state: SyncState) => void>();
  /** Set by the page: called after a successful sync. */
  onSynced: (() => void) | null = null;
  /** Set by the page: called when the server answered 401. */
  onUnauthorized: (() => void) | null = null;

  constructor(
    readonly queue: OfflineQueue,
    readonly baseUrl: string = location.origin,
  ) {}

  /** Current state; `online` when nothing is waiting and the server answers. */
  get state(): SyncState {
    if (this.syncing) return 'syncing';
    if (!this.reachable) return 'offline';
    if (this.last === 'error') return 'error';
    if (this.last === 'synced') return 'synced';
    return 'online';
  }

  /** Subscribes to state changes. Returns the unsubscribe function. */
  onState(listener: (state: SyncState) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private emit(): void {
    const state = this.state;
    this.listeners.forEach((l) => l(state));
  }

  /** The page learned that the phone is (not) reachable. Coming back sends the queue. */
  setReachable(reachable: boolean): void {
    if (reachable === this.reachable) return;
    this.reachable = reachable;
    clearInterval(this.probe);
    if (reachable) {
      this.emit();
      void this.flush();
    } else {
      this.probe = setInterval(() => void this.check(), PROBE_MS);
      this.emit();
    }
  }

  private async check(): Promise<void> {
    try {
      const res = await fetch(new URL('/api/v1/me', this.baseUrl), { credentials: 'same-origin' });
      if (res.status !== 503 && res.status < 502) this.setReachable(true);
    } catch {
      /* still away */
    }
  }

  /** Called after a change was queued: the state shows the waiting changes, a fresh change clears `synced`. */
  queued(): void {
    this.last = 'none';
    this.emit();
  }

  /** One sync request with every waiting change. Resolves with the answer, or null when there was nothing to send or the server is unreachable. */
  flush(): Promise<SyncResponse | null> {
    if (this.running) {
      this.rerun = true;
      return this.running;
    }
    this.running = this.run().finally(() => {
      this.running = null;
      if (this.rerun) {
        this.rerun = false;
        void this.flush();
      }
    });
    return this.running;
  }

  private async run(): Promise<SyncResponse | null> {
    const all = await this.queue.all();
    if (!all.length) return null;
    const ops = all.slice(0, MAX_BATCH);
    const more = all.length > ops.length;
    this.syncing = true;
    this.emit();
    try {
      const res = await fetch(new URL('/api/v1/sync', this.baseUrl), {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ ops, clientTime: Date.now() }),
      });
      if (res.status === 401) {
        this.syncing = false;
        this.emit();
        this.onUnauthorized?.();
        return null;
      }
      if (res.status === 502 || res.status === 503 || res.status === 504) throw new TypeError('unreachable');
      if (res.status >= 400 && res.status < 500) {
        // Permanently refused (bad request, too large): drop the batch so the queue cannot stay stuck.
        await this.queue.remove(ops.map((o) => o.opId));
        this.syncing = false;
        this.last = 'error';
        this.emit();
        return null;
      }
      if (!res.ok) {
        this.syncing = false;
        this.last = 'error';
        this.emit();
        return null;
      }
      const answer = (await res.json()) as SyncResponse;
      await this.queue.remove(answer.results.map((r) => r.opId));
      this.syncing = false;
      this.last = 'synced';
      this.emit();
      this.onSynced?.();
      if (more) this.rerun = true;
      return answer;
    } catch {
      this.syncing = false;
      this.reachable = true;
      this.setReachable(false);
      return null;
    }
  }
}
