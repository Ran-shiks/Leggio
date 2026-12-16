import type { QueuedOp } from './types';

/** IndexedDB database and store of the offline queue (tests may read it with `indexedDB.open`). */
export const QUEUE_DB = 'leggio-offline';
export const QUEUE_DB_VERSION = 1;
export const QUEUE_STORE = 'ops';
const PROFILE_KEY = 'leggio-offline-profile';

/** Profile id of the logged-in browser: from `/me`, else the last one seen (the page may open while the phone is away). */
async function currentProfile(baseUrl: string): Promise<string> {
  try {
    const res = await fetch(new URL('/api/v1/me', baseUrl), { credentials: 'same-origin' });
    if (res.ok) {
      const id = String(((await res.json()) as { profile?: { id?: string } }).profile?.id ?? '');
      if (id) {
        localStorage.setItem(PROFILE_KEY, id);
        return id;
      }
    }
    if (res.status === 401) localStorage.removeItem(PROFILE_KEY);
  } catch {
    /* offline: use the last known profile */
  }
  return localStorage.getItem(PROFILE_KEY) ?? '';
}

function done<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

function finished(tx: IDBTransaction): Promise<void> {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
    tx.onabort = () => reject(tx.error);
  });
}

/**
 * The offline queue (US-5.01): changes the reader could not send, kept in IndexedDB so they survive a closed tab.
 * One record per change, keyPath `opId`, ordered by `clientUpdatedAt` then insertion.
 */
export class OfflineQueue {
  private db: Promise<IDBDatabase> | null = null;
  private readonly listeners = new Set<(count: number) => void>();
  private seq = 0;
  private profile: Promise<string> | null = null;

  constructor(private readonly baseUrl: string = location.origin) {}

  private profileId(): Promise<string> {
    this.profile ??= currentProfile(this.baseUrl);
    return this.profile;
  }

  /** Rows of this profile; rows of any other profile are dropped (never replayed into the wrong profile). */
  private async mine(db: IDBDatabase): Promise<(QueuedOp & { seq?: number; profileId?: string })[]> {
    const me = await this.profileId();
    const rows = await done<(QueuedOp & { seq?: number; profileId?: string })[]>(
      db.transaction(QUEUE_STORE).objectStore(QUEUE_STORE).getAll(),
    );
    const foreign = rows.filter((r) => r.profileId !== undefined && r.profileId !== me);
    if (foreign.length && me) {
      const tx = db.transaction(QUEUE_STORE, 'readwrite');
      for (const r of foreign) tx.objectStore(QUEUE_STORE).delete(r.opId);
      await finished(tx);
    }
    return rows.filter((r) => r.profileId === undefined || r.profileId === me);
  }

  private open(): Promise<IDBDatabase> {
    this.db ??= new Promise((resolve, reject) => {
      const request = indexedDB.open(QUEUE_DB, QUEUE_DB_VERSION);
      request.onupgradeneeded = () => {
        if (!request.result.objectStoreNames.contains(QUEUE_STORE)) {
          request.result.createObjectStore(QUEUE_STORE, { keyPath: 'opId' });
        }
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error);
    });
    return this.db;
  }

  private async notify(): Promise<void> {
    const count = await this.count();
    this.listeners.forEach((l) => l(count));
  }

  /** Adds one change (the same `opId` twice is stored once). */
  async enqueue(op: QueuedOp): Promise<void> {
    const db = await this.open();
    const profileId = await this.profileId();
    const tx = db.transaction(QUEUE_STORE, 'readwrite');
    tx.objectStore(QUEUE_STORE).put({
      ...op,
      ...(profileId ? { profileId } : {}),
      seq: Date.now() * 1000 + (this.seq++ % 1000),
    });
    await finished(tx);
    await this.notify();
  }

  /**
   * Adds one change and removes the waiting ones `replaces` matches, in ONE transaction: a reader of the queue (the
   * sync that runs when the page starts) sees either the old change or the new one, never the gap between them.
   */
  async replace(op: QueuedOp, replaces: (old: QueuedOp) => boolean): Promise<void> {
    const db = await this.open();
    const profileId = await this.profileId();
    const tx = db.transaction(QUEUE_STORE, 'readwrite');
    const store = tx.objectStore(QUEUE_STORE);
    const rows = store.getAll();
    rows.onsuccess = () => {
      for (const r of rows.result as (QueuedOp & { profileId?: string })[]) {
        if ((r.profileId === undefined || r.profileId === profileId) && replaces(r)) store.delete(r.opId);
      }
      store.put({
        ...op,
        ...(profileId ? { profileId } : {}),
        seq: Date.now() * 1000 + (this.seq++ % 1000),
      });
    };
    await finished(tx);
    await this.notify();
  }

  /** Every waiting change, oldest first. */
  async all(): Promise<QueuedOp[]> {
    const db = await this.open();
    const rows = await this.mine(db);
    rows.sort((a, b) => a.clientUpdatedAt - b.clientUpdatedAt || (a.seq ?? 0) - (b.seq ?? 0));
    return rows.map(({ opId, type, payload, clientUpdatedAt }) => ({ opId, type, payload, clientUpdatedAt }));
  }

  async count(): Promise<number> {
    const db = await this.open();
    return (await this.mine(db)).length;
  }

  /** Removes the changes the server answered (any status). */
  async remove(opIds: string[]): Promise<void> {
    if (!opIds.length) return;
    const db = await this.open();
    const tx = db.transaction(QUEUE_STORE, 'readwrite');
    for (const id of opIds) tx.objectStore(QUEUE_STORE).delete(id);
    await finished(tx);
    await this.notify();
  }

  /** Calls `listener` with the new count after every change of the queue (same tab). Returns the unsubscribe function. */
  onChange(listener: (count: number) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }
}
