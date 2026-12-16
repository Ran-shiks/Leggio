/** US-4.02, 4.04, 4.05, 4.07 (web): the guest's library, forbidden pages, and the guests page of the admin. */
import { expect, type Page } from '@playwright/test';
import { createBdd } from 'playwright-bdd';
import { demo } from '../support/t3-demo';
import {
  adminBrowser,
  cardOn,
  closeExtras,
  ensureBook,
  guestBrowser,
  guestOf,
  openLibraryOn,
  putOnShelves,
  ready,
  setSharedShelves,
  shareWith,
  shelfWithBook,
  t4,
  waitFor,
} from '../support/t4-browser';
import { guests } from '../support/t4-demo';
import { Given, test, Then, When } from '../support/world';

const { After } = createBdd(test);
After(async ({ world }) => closeExtras(world));

const fixtureOf = (title: string): string => `${title.toLowerCase().replace(/\s+/g, '-')}.epub`;

// --- backgrounds ---

Given(
  'the shelves {string} with {string} and {string} with {string} exist',
  async ({ world }, shelfA: string, titleA: string, shelfB: string, titleB: string) => {
    await shelfWithBook(world, shelfA, titleA, fixtureOf(titleA));
    await shelfWithBook(world, shelfB, titleB, fixtureOf(titleB));
  },
);

Given('the book {string} is on no shelf', async ({ world }, title: string) => {
  await ready(world);
  const book = await ensureBook(title, fixtureOf(title));
  await putOnShelves(world, book.id, []);
});

Given('{string} is a guest connected from a browser', async ({ world }, name: string) => {
  await shareWith(world, name, []);
  await guestBrowser(world, name);
});

Given('{string} is a guest', async ({ world }, name: string) => {
  await shareWith(world, name, []);
});

Given(
  'the shelf {string} with {string} is shared with the guest {string}',
  async ({ world }, shelf: string, title: string, name: string) => {
    await shelfWithBook(world, shelf, title, fixtureOf(title));
    await shareWith(world, name, [shelf]);
  },
);

Given(
  'the shelf {string} with {string} is shared with the guests {string} and {string}',
  async ({ world }, shelf: string, title: string, a: string, b: string) => {
    await shelfWithBook(world, shelf, title, fixtureOf(title));
    await shareWith(world, a, [shelf]);
    await shareWith(world, b, [shelf]);
  },
);

Given(
  'the shelf {string} with {string} is shared with him',
  async ({ world }, shelf: string, title: string) => {
    await shelfWithBook(world, shelf, title, fixtureOf(title));
    await shareWith(world, t4(world).lastGuest!, [shelf]);
  },
);

// --- US-4.02 ---

Given(
  '{string} has the library open with {string} visible',
  async ({ world }, name: string, title: string) => {
    await setSharedShelves(world, name, ['Novels']);
    const page = await guestBrowser(world, name);
    await openLibraryOn(page, 'guest');
    await expect(cardOn(page, await demo.book(title))).toBeVisible();
  },
);

When('I stop sharing {string} with {string}', async ({ world }, shelf: string, name: string) => {
  await setSharedShelves(
    world,
    name,
    guestOf(world, name).shelfNames.filter((n) => n !== shelf),
  );
});

Then(
  '{string} disappears from his library within {int} seconds',
  async ({ world }, title: string, seconds: number) => {
    // No reload: the open page must learn about it from library.changed.
    const page = t4(world).pages.get(t4(world).lastGuest!)!;
    await expect(cardOn(page, await demo.book(title))).toHaveCount(0, waitFor(seconds));
  },
);

When('I open the guest {string} in the browser as the admin', async ({ world }, name: string) => {
  const page = await adminBrowser(world);
  await openLibraryOn(page, 'owner');
  await page.getByTestId('nav-guests').click();
  await expect(page.getByTestId('guests-list')).toBeVisible();
  await page.getByTestId(`guest-open-${guestOf(world, name).profileId}`).click();
  await expect(page.getByTestId('guest-name-input')).toHaveValue(name);
});

Then(
  'I can tick the shelves {string} and {string} to share them with him',
  async ({ world }, a: string, b: string) => {
    const page = t4(world).pages.get('admin')!;
    const guest = guestOf(world, t4(world).lastGuest!);
    for (const name of [a, b]) {
      const box = page.getByTestId(`guest-shelf-${(await demo.shelf(name)).id}`);
      await expect(box).not.toBeChecked();
      await box.check();
      await expect(box).toBeChecked();
    }
    const ids = [(await demo.shelf(a)).id, (await demo.shelf(b)).id];
    await expect
      .poll(async () => (await guests.list()).find((g) => g.id === guest.profileId)?.shelfIds.sort())
      .toEqual(ids.sort());
  },
);

// --- US-4.04 ---

async function openGuestLibrary(world: Parameters<typeof t4>[0], name: string): Promise<Page> {
  const page = await guestBrowser(world, name);
  await openLibraryOn(page, 'guest');
  await expect(cardOn(page, await demo.book('Emma'))).toBeVisible();
  return page;
}

When('{string} opens his library', async ({ world }, name: string) => {
  await openGuestLibrary(world, name);
});

Then('he sees no {string} button and no upload area', async ({ world }, label: string) => {
  const page = t4(world).pages.get(t4(world).lastGuest!)!;
  const me = await (await page.request.get('/api/v1/me')).json();
  expect(me.permissions, 'GET /me').toEqual({ canDownload: false, canUpload: false });
  await expect(page.locator('[data-testid^="book-download-"]')).toHaveCount(0);
  await expect(page.getByRole('button', { name: label })).toHaveCount(0);
  await expect(page.getByRole('link', { name: label })).toHaveCount(0);
  for (const id of ['upload-dropzone', 'upload-input', 'upload-shelf'])
    await expect(page.getByTestId(id)).toHaveCount(0);
});

// --- US-4.05 ---

When('{string} uses the browser', async ({ world }, name: string) => {
  await openGuestLibrary(world, name);
});

const MANAGEMENT_IDS = ['nav-shelves', 'nav-devices', 'nav-server', 'nav-guests'];
const MANAGEMENT_WORDS = /Delete|Shelves|Devices|Guests|Server|Details|Backup/;

Then(
  'he sees no option to delete books, manage shelves, edit book details, manage devices or guests, back up, or change server settings',
  async ({ world }) => {
    const s = t4(world);
    const page = s.pages.get(s.lastGuest!)!;
    const emma = await demo.book('Emma');
    await expect(page.getByTestId('nav-library')).toBeVisible();
    for (const id of MANAGEMENT_IDS) await expect(page.getByTestId(id)).toHaveCount(0);
    await expect(page.locator('[data-testid^="book-delete-"]')).toHaveCount(0);
    await expect(page.locator('[data-testid^="book-details-"]')).toHaveCount(0);
    // The book menu of a guest never offers Delete or Details (it may offer nothing at all).
    for (const menuButton of await page.locator('[data-testid^="book-menu-"]').all()) {
      await menuButton.click();
      await expect(page.getByRole('menuitem', { name: /^(Delete|Details)$/ })).toHaveCount(0);
      await page.keyboard.press('Escape');
    }
    await expect(page.getByRole('button', { name: MANAGEMENT_WORDS })).toHaveCount(0);
    await expect(page.getByRole('link', { name: MANAGEMENT_WORDS })).toHaveCount(0);

    // Typing the address of a management page shows "forbidden", never the page.
    for (const hash of ['#/shelves', '#/devices', '#/server', '#/guests', `#/books/${emma.id}`]) {
      await page.goto(`/${hash}`);
      await expect(page.getByTestId('forbidden-page'), hash).toBeVisible();
      await expect(page.getByTestId('forbidden-page')).toContainText('You are not allowed to do this');
      await expect(page.getByTestId('guests-list')).toHaveCount(0);
      await expect(page.getByTestId('shelf-new-name')).toHaveCount(0);
    }
  },
);

// --- US-4.07 ---

When('I open {string} in the browser as the admin', async ({ world }, what: string) => {
  expect(what).toBe('Guests');
  const page = await adminBrowser(world);
  await openLibraryOn(page, 'owner');
  await page.getByTestId('nav-guests').click();
  await expect(page.getByTestId('guests-list')).toBeVisible();
});

Then("I can change {word}'s shared shelves and permissions", async ({ world }, name: string) => {
  const page = t4(world).pages.get('admin')!;
  const guest = guestOf(world, name);
  const row = page.getByTestId(`guest-row-${guest.profileId}`);
  await expect(row.getByTestId('guest-name')).toHaveText(name);
  await expect(row.getByTestId('guest-permissions')).toHaveText('No download, no upload');
  await expect(row.getByTestId('guest-shelves')).not.toContainText('Novels');
  await row.getByTestId(`guest-open-${guest.profileId}`).click();

  const novels = (await demo.shelf('Novels')).id;
  const box = page.getByTestId(`guest-shelf-${novels}`);
  await box.check();
  await expect(box).toBeChecked();
  await page.getByTestId('guest-can-download').check();
  await page.getByTestId('guest-can-upload').check();
  const phoneSees = async () => (await guests.list()).find((g) => g.id === guest.profileId);
  await expect.poll(async () => (await phoneSees())?.shelfIds).toEqual([novels]);
  await expect.poll(async () => (await phoneSees())?.canDownload).toBe(true);
  await expect.poll(async () => (await phoneSees())?.canUpload).toBe(true);

  // And back: the same controls take the powers away again.
  await page.getByTestId('guest-can-download').uncheck();
  await box.uncheck();
  await expect.poll(async () => (await phoneSees())?.canDownload).toBe(false);
  await expect.poll(async () => (await phoneSees())?.shelfIds).toEqual([]);
});
