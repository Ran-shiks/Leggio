/** What the T4 steps share: scenario state, guests and the admin in their own browsers, the shelves of the stories. */
import { expect, type APIRequestContext, type BrowserContext, type Page } from '@playwright/test';
import { demo, type PhoneBook } from './t3-demo';
import { DEMO_ORIGIN } from './t3-ports';
import { adminApi, guests, okJson, type GuestCredentials } from './t4-demo';
import type { FixtureBook } from './fixtures';
import type { World } from './world';

export const EMMA_FILE = 'emma.epub';
/** emma.epub is not in the T1/T2 fixture table; the reader helpers of T2 only need these fields. */
export const EMMA: FixtureBook = {
  id: 'emma',
  format: 'epub',
  title: 'Emma',
  author: 'Jane Austen',
  file: EMMA_FILE,
};

interface KnownGuest extends GuestCredentials {
  name: string;
  shelfNames: string[];
}

export interface T4State {
  code: string;
  ready: boolean;
  guests: Map<string, KnownGuest>;
  lastGuest?: string;
  /** Pages of this scenario by who sits at them ("admin" or a guest's name); the first one is `world.page`. */
  pages: Map<string, Page>;
  contexts: BrowserContext[];
  admin?: APIRequestContext;
  quote?: string;
  annotationId?: string;
  bookId?: string;
}

const states = new WeakMap<World, T4State>();

export function t4(world: World): T4State {
  let s = states.get(world);
  if (!s) {
    s = { code: '', ready: false, guests: new Map(), pages: new Map(), contexts: [] };
    states.set(world, s);
  }
  return s;
}

/** Every T4 story starts from the fresh demo data ("the server is running" is implied by the stories' backgrounds). */
export async function ready(world: World): Promise<T4State> {
  const s = t4(world);
  if (!s.ready) {
    s.code = (await demo.reset()).code;
    expect(s.code, 'the demo server must show a 6-digit code').toMatch(/^\d{6}$/);
    s.admin = await adminApi(s.code);
    s.ready = true;
  }
  return s;
}

export async function closeExtras(world: World): Promise<void> {
  const s = t4(world);
  for (const c of s.contexts) await c.close().catch(() => undefined);
  await s.admin?.dispose();
}

export const waitFor = (seconds: number) => ({ timeout: seconds * 1000 + 500 });

// --- the phone's shelves, through the admin API ---

export async function ensureShelf(world: World, name: string): Promise<string> {
  const s = await ready(world);
  const list = await okJson<{ id: string; name: string }[]>(await s.admin!.get('/api/v1/shelves'));
  const found = list.find((x) => x.name === name);
  if (found) return found.id;
  return (await okJson<{ id: string }>(await s.admin!.post('/api/v1/shelves', { data: { name } }))).id;
}

export async function ensureBook(title: string, fixture: string): Promise<PhoneBook> {
  if (!(await demo.library()).some((b) => b.title === title)) await demo.importFixture(fixture);
  return demo.book(title);
}

export async function putOnShelves(world: World, bookId: string, shelfNames: string[]): Promise<void> {
  const s = await ready(world);
  const shelfIds = await Promise.all(shelfNames.map((n) => ensureShelf(world, n)));
  const res = await s.admin!.patch(`/api/v1/books/${bookId}`, { data: { shelfIds } });
  await okJson(res);
}

/** The shelves of the stories: "Novels" holds Emma only (Dracula, the demo's other novel, goes off every shelf). */
export async function shelfWithBook(world: World, shelf: string, title: string, fixture: string) {
  await ready(world);
  const book = await ensureBook(title, fixture);
  await putOnShelves(world, book.id, [shelf]);
  return book;
}

// --- guests ---

/** The guest exists (created on first mention) and has at least these shelves shared. */
export async function shareWith(world: World, name: string, shelfNames: string[]): Promise<KnownGuest> {
  const s = await ready(world);
  let guest = s.guests.get(name);
  if (!guest) {
    const made = await guests.create(name, { shelfNames });
    guest = { ...made, name, shelfNames: [...shelfNames] };
    s.guests.set(name, guest);
  } else {
    guest.shelfNames = [...new Set([...guest.shelfNames, ...shelfNames])];
    await guests.shareExactly(guest.profileId, guest.shelfNames);
  }
  s.lastGuest = name;
  return guest;
}

export async function setSharedShelves(world: World, name: string, shelfNames: string[]): Promise<void> {
  const guest = t4(world).guests.get(name)!;
  guest.shelfNames = [...shelfNames];
  await guests.shareExactly(guest.profileId, shelfNames);
}

export function guestOf(world: World, name: string): KnownGuest {
  const guest = t4(world).guests.get(name);
  if (!guest) throw new Error(`no guest named "${name}" was created in this scenario`);
  return guest;
}

// --- browsers ---

/** Device credentials in localStorage as the entry page leaves them, plus a session from the real join. */
async function enter(page: Page, code: string, deviceId: string, secret: string): Promise<void> {
  await page.addInitScript(
    ([id, sec]) => {
      localStorage.setItem('leggio.deviceId', id);
      localStorage.setItem('leggio.deviceSecret', sec);
    },
    [deviceId, secret],
  );
  const res = await page.request.post('/api/v1/auth/join', {
    data: { code, deviceId, deviceSecret: secret },
  });
  expect(res.status(), `join: ${await res.text()}`).toBe(200);
}

async function pageFor(world: World, who: string): Promise<{ page: Page; fresh: boolean }> {
  const s = t4(world);
  const known = s.pages.get(who);
  if (known) return { page: known, fresh: false };
  let page = world.page;
  if (s.pages.size > 0) {
    const browser = world.page.context().browser()!;
    const context = await browser.newContext({ baseURL: DEMO_ORIGIN });
    s.contexts.push(context);
    page = await context.newPage();
  }
  s.pages.set(who, page);
  return { page, fresh: true };
}

/** The browser of this guest, entered with his device (first one is the scenario's own page). */
export async function guestBrowser(world: World, name: string): Promise<Page> {
  const s = await ready(world);
  const { page, fresh } = await pageFor(world, name);
  if (fresh) {
    const guest = guestOf(world, name);
    await enter(page, s.code, guest.deviceId, guest.deviceSecret);
  }
  return page;
}

/** A browser entered as the admin ("Laptop"). */
export async function adminBrowser(world: World): Promise<Page> {
  const s = await ready(world);
  const { page, fresh } = await pageFor(world, 'admin');
  if (fresh) {
    const device = await demo.trustedDevice('Laptop');
    await enter(page, s.code, device.deviceId, device.deviceSecret);
  }
  return page;
}

/** Opens the library of a page and waits until the page knows who it is. */
export async function openLibraryOn(page: Page, role: 'guest' | 'owner'): Promise<void> {
  await page.goto('/#/');
  await expect(page.locator(`#app[data-role="${role}"]`)).toBeVisible();
}

export const cardOn = (page: Page, book: PhoneBook) => page.getByTestId(`book-card-${book.id}`);

/** Opens a book from the library grid, as a person does, and waits for the reader. */
export async function openBookOn(world: World, page: Page, role: 'guest' | 'owner', book: PhoneBook) {
  await openLibraryOn(page, role);
  await cardOn(page, book).click();
  await expect(page).toHaveURL(/\/reader\/\?.*book=/);
  await expect(page.getByTestId('reader-view')).toBeVisible();
  world.page = page;
  world.book = { ...EMMA, id: book.id };
  t4(world).bookId = book.id;
}
