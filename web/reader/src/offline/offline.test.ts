import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { OfflineQueue } from './queue';
import { SyncClient } from './SyncClient';
import type { QueuedOp, SyncResponse } from './types';

const BASE = 'http://phone.test';

function op(i: number): QueuedOp {
  return {
    opId: `op-${i}`,
    type: 'state.put',
    payload: {
      bookId: 'b',
      locator: { v: 1, kind: 'position', progression: 0.1 },
      progression: 0.1,
    } as never,
    clientUpdatedAt: 1000 + i,
  };
}

/** The part of OfflineQueue that SyncClient uses, over an array. */
class MemoryQueue {
  rows: QueuedOp[];
  removed: string[][] = [];
  constructor(rows: QueuedOp[]) {
    this.rows = rows;
  }
  all(): Promise<QueuedOp[]> {
    return Promise.resolve([...this.rows]);
  }
  remove(ids: string[]): Promise<void> {
    this.removed.push(ids);
    this.rows = this.rows.filter((r) => !ids.includes(r.opId));
    return Promise.resolve();
  }
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('SyncClient', () => {
  it('sends a queue of more than 500 ops in chunks of 500 with clientTime until all are applied', async () => {
    const queue = new MemoryQueue(Array.from({ length: 1200 }, (_, i) => op(i)));
    const sizes: number[] = [];
    const fetchMock = vi.fn((_url: unknown, init: { body: string }) => {
      const body = JSON.parse(init.body) as { ops: QueuedOp[]; clientTime: number };
      sizes.push(body.ops.length);
      expect(typeof body.clientTime).toBe('number');
      const answer: SyncResponse = {
        results: body.ops.map((o) => ({ opId: o.opId, status: 'applied', effectiveAt: 1, error: null })),
        serverTime: 1,
        clockOffsetMs: 0,
      };
      return Promise.resolve(new Response(JSON.stringify(answer), { status: 200 }));
    });
    vi.stubGlobal('fetch', fetchMock);
    const client = new SyncClient(queue as never, BASE);
    await client.flush();
    await vi.waitFor(() => expect(queue.rows.length).toBe(0));
    expect(sizes).toEqual([500, 500, 200]);
    expect(new Set(queue.removed.flat()).size).toBe(1200);
  });

  it('drops a batch the server refuses with a 4xx so the queue cannot stay stuck', async () => {
    const queue = new MemoryQueue([op(1), op(2)]);
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve(new Response('{}', { status: 413 }))),
    );
    const client = new SyncClient(queue as never, BASE);
    await client.flush();
    expect(queue.rows).toEqual([]);
    expect(client.state).toBe('error');
  });

  it('keeps the queue when the phone is unreachable (503)', async () => {
    const queue = new MemoryQueue([op(1)]);
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve(new Response('{}', { status: 503 }))),
    );
    const client = new SyncClient(queue as never, BASE);
    await client.flush();
    expect(queue.rows.length).toBe(1);
    expect(client.state).toBe('offline');
    client.setReachable(true); // stops the probe interval
  });
});

// ---- a tiny IndexedDB, enough for OfflineQueue ----

type Row = QueuedOp & { profileId?: string };

function fakeIndexedDb(store: Map<string, Row>) {
  const request = <T>(run: () => T) => {
    const r: { result?: T; onsuccess: null | (() => void); onerror: null | (() => void) } = {
      onsuccess: null,
      onerror: null,
    };
    queueMicrotask(() => {
      r.result = run();
      r.onsuccess?.();
    });
    return r;
  };
  const db = {
    objectStoreNames: { contains: () => true },
    createObjectStore: () => undefined,
    transaction: () => {
      const tx: {
        oncomplete: null | (() => void);
        onerror: null;
        onabort: null;
        objectStore: () => unknown;
      } = {
        oncomplete: null,
        onerror: null,
        onabort: null,
        objectStore: () => ({
          getAll: () => request(() => [...store.values()].map((r) => ({ ...r }))),
          put: (row: Row) => request(() => void store.set(row.opId, row)),
          delete: (key: string) => request(() => void store.delete(key)),
        }),
      };
      setTimeout(() => tx.oncomplete?.(), 0);
      return tx;
    },
  };
  return {
    open: () => {
      const r: {
        result: unknown;
        onsuccess: null | (() => void);
        onerror: null;
        onupgradeneeded: null | (() => void);
      } = {
        result: db,
        onsuccess: null,
        onerror: null,
        onupgradeneeded: null,
      };
      queueMicrotask(() => {
        r.onupgradeneeded?.();
        r.onsuccess?.();
      });
      return r;
    },
  };
}

describe('OfflineQueue profile keying', () => {
  let store: Map<string, Row>;
  let me: string;

  beforeEach(() => {
    store = new Map();
    me = 'owner';
    const local = new Map<string, string>();
    vi.stubGlobal('indexedDB', fakeIndexedDb(store));
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => local.get(k) ?? null,
      setItem: (k: string, v: string) => void local.set(k, v),
      removeItem: (k: string) => void local.delete(k),
    });
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve(new Response(JSON.stringify({ profile: { id: me } }), { status: 200 }))),
    );
  });

  it('stamps new ops with the profile of /me', async () => {
    const queue = new OfflineQueue(BASE);
    await queue.enqueue(op(1));
    expect(store.get('op-1')?.profileId).toBe('owner');
    expect((await queue.all()).map((o) => o.opId)).toEqual(['op-1']);
  });

  it('drops and never returns the rows of another profile', async () => {
    await new OfflineQueue(BASE).enqueue(op(1));
    await new OfflineQueue(BASE).enqueue(op(2));
    me = 'guest-7';
    const guestQueue = new OfflineQueue(BASE);
    expect(await guestQueue.all()).toEqual([]);
    expect(await guestQueue.count()).toBe(0);
    expect(store.size).toBe(0);
  });

  it('keeps the rows of the same profile and rows written before profiles were recorded', async () => {
    await new OfflineQueue(BASE).enqueue(op(1));
    store.set('legacy', { ...op(2), opId: 'legacy' });
    const ops = await new OfflineQueue(BASE).all();
    expect(ops.map((o) => o.opId).sort()).toEqual(['legacy', 'op-1']);
  });
});
