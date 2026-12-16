/** What the T3 steps share: scenario state, entering as admin, opening pages and books in the PC browser. */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { expect, type Download, type Page } from '@playwright/test';
import { fixtureByTitle, fixturesDir } from './fixtures';
import { demo, type PhoneBook } from './t3-demo';
import { rangeLocator } from './t2-seed';
import type { World } from './world';

export interface T3State {
  code: string;
  devices: Map<string, { id: string; secret: string }>;
  quote?: string;
  colour?: number;
  annotationId?: string;
  textBefore?: string;
  progressBefore?: number;
  coloursBefore?: string;
  download?: Promise<Download>;
  coverBefore?: Buffer | null;
  bookId?: string;
  lastShelf?: string;
  settings?: { idleTimeoutMin: number; maxClients: number };
}

const states = new WeakMap<World, T3State>();

export function t3(world: World): T3State {
  let s = states.get(world);
  if (!s) {
    s = { code: '', devices: new Map() };
    states.set(world, s);
    // A shelf delete may ask "are you sure": the story only says "I delete the shelf".
    world.page.on('dialog', (d) => void d.accept());
  }
  return s;
}

export const waitFor = (seconds: number) => ({ timeout: seconds * 1000 + 500 });

/** The fixture file as bytes (for drops and cover uploads). */
export const fixtureBytes = (name: string): Buffer => readFileSync(join(fixturesDir, name));
export const fixturePath = (name: string): string => join(fixturesDir, name);

/**
 * "A browser is connected as the admin": a device approved before (demo control route), its id and secret in
 * localStorage as the entry page leaves them, and a session cookie from the real join with the current code.
 */
export async function enterAsAdmin(world: World, label: string): Promise<void> {
  const s = t3(world);
  let device = s.devices.get(label);
  if (!device) {
    const d = await demo.trustedDevice(label);
    device = { id: d.deviceId, secret: d.deviceSecret };
    s.devices.set(label, device);
  }
  await world.page.addInitScript(
    ([id, secret]) => {
      localStorage.setItem('leggio.deviceId', id);
      localStorage.setItem('leggio.deviceSecret', secret);
    },
    [device.id, device.secret],
  );
  const res = await world.page.request.post('/api/v1/auth/join', {
    data: { code: s.code, deviceId: device.id, deviceSecret: device.secret },
  });
  expect(res.status(), `join as "${label}": ${await res.text()}`).toBe(200);
}

export async function openLibrary(world: World): Promise<void> {
  await world.page.goto('/#/');
  await expect(world.page.getByTestId('library-grid')).toBeVisible();
  // docs/design/UI.md, mockup browser-01: one "Shelf: All ▾" chip and "Sort: <current> ▾" (no chip row, no bare select).
  await expect(world.page.getByTestId('shelf-filter')).toHaveText(/^\s*Shelf: All\s*▾?\s*$/);
  await expect(world.page.getByTestId('library-sort')).toHaveText(/^\s*Sort: \S[^\n]*$/);
}

/** The PC bottom bar (UI.md, mockup browser-03): progress slider and "42% · Cap. 7 · 12 min left in chapter · 3 notes on this page".
 *  `progress-text` and `time-left` stay inside it; the notes count has the test id `notes-on-page`. */
export async function expectBottomBar(page: Page): Promise<void> {
  await expect(page.getByTestId('progress-slider')).toBeVisible();
  const line = page.getByTestId('bottom-line');
  await expect(line).toHaveText(/^\s*\d+% · .+ · [1-9]\d* min left in chapter · \d+ notes? on this page\s*$/);
  await expect(line.getByTestId('progress-text')).toBeVisible();
  await expect(line.getByTestId('time-left')).toHaveText(/^[1-9]\d* min left in chapter$/);
  await expect(line.getByTestId('notes-on-page')).toHaveText(/^\d+ notes? on this page$/);
  // The two panel buttons stay available as icon buttons with their labels and ids.
  await expect(page.getByTestId('bookmark-button')).toHaveAttribute('aria-label', 'Bookmark this page');
  await expect(page.getByTestId('annotations-button')).toHaveAttribute('aria-label', 'Annotations');
}

/** Chooses a shelf in the "Shelf: ... ▾" menu ("All shelves" or a shelf name) and checks the chip follows. */
export async function chooseShelf(page: Page, shelfName: string | 'All shelves'): Promise<void> {
  const chip = page.getByTestId('shelf-filter');
  // The old row of shelf chips is gone: no button is named after a shelf until the menu is open.
  await expect(page.getByRole('button', { name: shelfName, exact: true })).toHaveCount(0);
  await chip.click();
  await expect(page.getByRole('menuitem', { name: 'All shelves', exact: true })).toBeVisible();
  await page.getByRole('menuitem', { name: shelfName, exact: true }).click();
  const shown = shelfName === 'All shelves' ? 'All' : shelfName;
  await expect(chip).toContainText(`Shelf: ${shown}`);
}

/** Opens the small menu button on the cover of a book and clicks one of its items (role menuitem). */
export async function chooseBookAction(
  page: Page,
  bookId: string,
  action: 'Download' | 'Details' | 'Delete',
): Promise<void> {
  const button = page.getByTestId(`book-menu-${bookId}`);
  await expect(button).toHaveAttribute('aria-label', 'Book menu');
  // The actions are no longer visible links on the card.
  await expect(page.getByRole('link', { name: action, exact: true })).toHaveCount(0);
  await expect(
    page.getByTestId(`book-card-${bookId}`).getByRole('button', { name: action, exact: true }),
  ).toHaveCount(0);
  await button.click();
  for (const name of ['Download', 'Details', 'Delete'])
    await expect(page.getByRole('menuitem', { name, exact: true })).toBeVisible();
  await page.getByRole('menuitem', { name: action, exact: true }).click();
}

export const card = (world: World, book: PhoneBook) => world.page.getByTestId(`book-card-${book.id}`);

/** Opens the book the way a person does: from the library grid. Leaves `world.book` ready for the T2 helpers. */
export async function openBookInBrowser(world: World, title: string): Promise<PhoneBook> {
  const book = await demo.book(title);
  await openLibrary(world);
  await card(world, book).click();
  await expect(world.page).toHaveURL(/\/reader\/\?.*book=/);
  await world.waitUntilShown();
  world.book = fixtureByTitle(title);
  t3(world).bookId = book.id;
  return book;
}

/** What the phone saves when it has read up to a place: a position locator, as the reader writes it.
 *  The CFI is the third element of the chapter's body (spine item n is /6/2n); for Dracula chapter 7 that is 42%. */
export function phonePosition(percent: number, chapterNumber: number) {
  const cfi = `epubcfi(/6/${chapterNumber * 2}!/4/6/1:0)`;
  return {
    v: 1,
    kind: 'position',
    epub: { cfi },
    pdf: null,
    progression: percent / 100,
    chapter: `Chapter ${chapterNumber}`,
  };
}

/** "I read X on the phone up to the sentence": a position at the start of the sentence's paragraph. */
export function positionOfSentence(sentence: string) {
  const range = rangeLocator(sentence);
  const start = range.epub!.cfi.replace(/^epubcfi\((.*?),.*$/, 'epubcfi($1/1:0)');
  return { ...range, kind: 'position', quote: undefined, epub: { cfi: start } };
}

export function readerPercent(text: string): number {
  const m = text.match(/(\d+)%/);
  if (!m) throw new Error(`no percentage in "${text}"`);
  return parseInt(m[1], 10);
}
