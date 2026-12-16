/**
 * What the T5 web steps share: the demo server's T5 control routes (the design notes, "T5 hooks"), the offline queue in
 * IndexedDB (database `leggio-offline`, store `ops`), and scenario state. Helpers throw with the route and status,
 * so a red run names what is missing.
 */
import { expect, type Page } from '@playwright/test';
import { fixtureByTitle } from './fixtures';
import { DEMO_ORIGIN } from './t3-ports';
import { demo, type PhoneBook } from './t3-demo';
import { enterAsAdmin, openLibrary, t3 } from './t3-browser';
import type { World } from './world';

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(`${DEMO_ORIGIN}${path}`, {
    method,
    headers: body === undefined ? {} : { 'content-type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`${method} ${path} answered ${res.status}: ${text.slice(0, 200)}`);
  return (text ? JSON.parse(text) : null) as T;
}

export const demoT5 = {
  setReachable: (reachable: boolean) => call('POST', '/__demo/connectivity', { reachable }),
  syncRequests: async (): Promise<string[][]> =>
    (await call<{ requests: string[][] }>('GET', '/__demo/sync-requests')).requests,
  clearSyncRequests: () => call('POST', '/__demo/sync-requests/clear'),
};

export interface T5State {
  quote?: string;
  colour?: number;
  book?: PhoneBook;
  contexts: { close(): Promise<void> }[];
}

const states = new WeakMap<World, T5State>();
export function t5(world: World): T5State {
  let s = states.get(world);
  if (!s) {
    s = { contexts: [] };
    states.set(world, s);
  }
  return s;
}

export async function closeExtras(world: World): Promise<void> {
  for (const c of t5(world).contexts) await c.close().catch(() => undefined);
  // Whatever a scenario did to the connection must not leak into the next one.
  await demoT5.setReachable(true).catch(() => undefined);
}

/** "Dracula is open in a browser connected as the admin": fresh demo data, admin entered, book opened from the library. */
export async function openDraculaAsAdmin(world: World): Promise<void> {
  const state = await demo.reset();
  expect(state.code, 'the demo server must show a 6-digit code').toMatch(/^\d{6}$/);
  t3(world).code = state.code;
  await demoT5.clearSyncRequests();
  await enterAsAdmin(world, 'Laptop');
  await openLibrary(world);
  const book = await demo.book('Dracula');
  await world.page.getByTestId(`book-card-${book.id}`).click();
  await expect(world.page).toHaveURL(/\/reader\/\?.*book=/);
  await world.waitUntilShown();
  world.book = fixtureByTitle('Dracula');
  t5(world).book = book;
}

/** The records of the offline queue, read from IndexedDB without ever creating the database. */
export async function queuedOps(page: Page): Promise<{ opId: string; type: string }[]> {
  return page.evaluate(async () => {
    const dbs = await indexedDB.databases();
    if (!dbs.some((d) => d.name === 'leggio-offline')) return [];
    return new Promise<{ opId: string; type: string }[]>((resolve, reject) => {
      const open = indexedDB.open('leggio-offline');
      open.onerror = () => reject(open.error);
      open.onsuccess = () => {
        const db = open.result;
        if (!db.objectStoreNames.contains('ops')) {
          db.close();
          resolve([]);
          return;
        }
        const all = db.transaction('ops', 'readonly').objectStore('ops').getAll();
        all.onerror = () => reject(all.error);
        all.onsuccess = () => {
          db.close();
          resolve(all.result as { opId: string; type: string }[]);
        };
      };
    });
  });
}

export const waitFor = (seconds: number) => ({ timeout: seconds * 1000 + 500 });
