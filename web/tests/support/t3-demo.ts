/**
 * The phone's side of the T3 scenarios: the `/__demo/*` control routes of the demo server (the design notes, "T3 hooks").
 * Every helper throws with the status and body of a failed call, so a red run names the route that is missing.
 */
import { type ChildProcess, spawn } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { DEMO_ORIGIN } from './t3-ports';

export interface PhoneBook {
  id: string;
  title: string;
  author: string;
  format: 'epub' | 'pdf';
  coverUrl: string | null;
  sizeBytes: number;
  source: string;
  shelfIds: string[];
  progression: number | null;
}
export interface PhoneShelf {
  id: string;
  name: string;
  bookCount: number;
}
export interface PhoneAnnotation {
  id: string;
  bookId: string;
  kind: 'highlight' | 'bookmark';
  color: number | null;
  locator: unknown;
  quote: string | null;
  note: string | null;
  createdAt: number;
  updatedAt: number;
  deletedAt: number | null;
}
export interface DemoState {
  code: string;
  pending: { id: string; label: string; remoteAddress: string }[];
  connected: number;
}
export interface TrustedDevice {
  deviceId: string;
  deviceSecret: string;
}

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

let restarted: ChildProcess | null = null;
process.on('exit', () => restarted?.kill());

/** The "Stop server" scenario ends the demo process; the next scenario starts it again the way the config does. */
async function ensureUp(): Promise<void> {
  const reachable = () =>
    fetch(`${DEMO_ORIGIN}/__demo/state`).then(
      () => true,
      () => false,
    );
  if (await reachable()) return;
  const repo = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
  restarted = spawn('scripts/demo-server.sh', ['--no-build'], { cwd: repo, stdio: 'ignore' });
  for (let i = 0; i < 240 && !(await reachable()); i++) await new Promise((r) => setTimeout(r, 1000));
}

export const demo = {
  /** "The server is running": fresh demo data, no sessions, no devices. */
  async reset(): Promise<DemoState> {
    await ensureUp();
    await call('POST', '/__demo/reset');
    return call('GET', '/__demo/state');
  },
  state: () => call<DemoState>('GET', '/__demo/state'),
  approve: (id: string) => call('POST', `/__demo/approve/${id}`),
  trustedDevice: (label: string) => call<TrustedDevice>('POST', '/__demo/trusted-device', { label }),
  importFixture: (fixture: string) => call('POST', '/__demo/phone/import', { fixture }),
  library: () => call<PhoneBook[]>('GET', '/__demo/phone/library'),
  shelves: () => call<PhoneShelf[]>('GET', '/__demo/phone/shelves'),
  annotations: (bookId: string) => call<PhoneAnnotation[]>('GET', `/__demo/phone/annotations/${bookId}`),
  serverSettings: () =>
    call<{ idleTimeoutMin: number; maxClients: number }>('GET', '/__demo/phone/server-settings'),
  saveAnnotation: (a: PhoneAnnotation) => call('PUT', '/__demo/phone/annotation', a),
  readUpTo: (bookId: string, locator: unknown, progression: number) =>
    call('PUT', `/__demo/phone/state/${bookId}`, { locator, progression }),

  async book(title: string): Promise<PhoneBook> {
    const book = (await demo.library()).find((b) => b.title === title);
    if (!book) throw new Error(`the phone's library has no book titled "${title}"`);
    return book;
  },
  async shelf(name: string): Promise<PhoneShelf> {
    const shelf = (await demo.shelves()).find((s) => s.name === name);
    if (!shelf) throw new Error(`the phone has no shelf "${name}"`);
    return shelf;
  },
};

/** A highlight (or note) saved on the phone, as `AnnotationDto`. */
export function highlightOnPhone(
  bookId: string,
  locator: unknown,
  quote: string,
  colour: number,
  note: string | null = null,
  id: string = crypto.randomUUID(),
): PhoneAnnotation {
  const now = Date.now();
  return {
    id,
    bookId,
    kind: 'highlight',
    color: colour,
    locator,
    quote,
    note,
    createdAt: now,
    updatedAt: now,
    deletedAt: null,
  };
}
