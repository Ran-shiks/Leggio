/** US-3.11: shelves, book details, deletion, server settings and stop, from the browser. */
/* eslint-disable no-empty-pattern -- steps that need no fixture still have to destructure one */
import { expect } from '@playwright/test';
import { demo, highlightOnPhone } from '../support/t3-demo';
import { DEMO_ORIGIN } from '../support/t3-ports';
import { chooseBookAction, fixturePath, openLibrary, t3 } from '../support/t3-browser';
import { Given, Then, type World } from '../support/world';
import { When } from '../support/t2-when';

const shelfRow = (world: World, name: string) =>
  world.page
    .locator('[data-testid^="shelf-row-"]')
    .filter({ has: world.page.getByTestId('shelf-name').filter({ hasText: name }) });

// --- shelves ---

When('I create the shelf {string} in the browser', async ({ world }, name: string) => {
  await world.page.goto('/#/shelves');
  await world.page.getByTestId('shelf-new-name').fill(name);
  await world.page.getByTestId('shelf-create').click();
  await expect(shelfRow(world, name)).toBeVisible();
  t3(world).lastShelf = name;
});

When('I rename it to {string}', async ({ world }, name: string) => {
  const row = shelfRow(world, t3(world).lastShelf!);
  await row.getByTestId('shelf-rename-input').fill(name);
  await row.getByTestId('shelf-rename-save').click();
  await expect(shelfRow(world, name)).toBeVisible();
  t3(world).lastShelf = name;
});

Then('the phone shows the shelf {string}', async ({}, name: string) => {
  await expect.poll(async () => (await demo.shelves()).map((s) => s.name)).toContain(name);
});

When('I delete the shelf {string}', async ({ world }, name: string) => {
  await shelfRow(world, name).getByTestId('shelf-delete').click();
  await expect(shelfRow(world, name)).toHaveCount(0);
});

Then('the phone shows no shelf {string}', async ({}, name: string) => {
  await expect.poll(async () => (await demo.shelves()).map((s) => s.name)).not.toContain(name);
});

// --- book details ---

async function coverBytes(world: World, coverUrl: string | null): Promise<Buffer | null> {
  if (!coverUrl) return null;
  const res = await world.page.request.get(coverUrl);
  return res.ok() ? await res.body() : null;
}

Given('the library contains a book with title {string}', async ({ world }, title: string) => {
  if (!(await demo.library()).some((b) => b.title === title)) await demo.importFixture(`${title}.pdf`);
  const book = await demo.book(title);
  const s = t3(world);
  s.bookId = book.id;
  s.coverBefore = await coverBytes(world, book.coverUrl ?? `/api/v1/books/${book.id}/cover`);
});

When(
  'I change its title to {string}, its author to {string} and upload a new cover',
  async ({ world }, title: string, author: string) => {
    await world.page.goto(`/#/books/${t3(world).bookId}`);
    await world.page.getByTestId('details-title').fill(title);
    await world.page.getByTestId('details-author').fill(author);
    await world.page.getByTestId('details-cover-input').setInputFiles(fixturePath('rosa-cover.jpg'));
    await world.page.getByTestId('details-save').click();
  },
);

Then(
  'the phone shows {string} by {string} with the new cover',
  async ({ world }, title: string, author: string) => {
    const s = t3(world);
    await expect
      .poll(async () => {
        const book = (await demo.library()).find((b) => b.id === s.bookId);
        return book ? [book.title, book.author] : null;
      })
      .toEqual([title, author]);
    const res = await world.page.request.get(`${DEMO_ORIGIN}/api/v1/books/${s.bookId}/cover`);
    expect(res.status()).toBe(200);
    expect(res.headers()['content-type']).toContain('image/jpeg');
    const after = await res.body();
    expect(s.coverBefore === null || !after.equals(s.coverBefore), 'the cover did not change').toBe(true);
  },
);

// --- delete a book ---

Given(
  '{string} has {int} highlights and {int} notes',
  async ({ world }, title: string, highlights: number, notes: number) => {
    const book = await demo.book(title);
    t3(world).bookId = book.id;
    for (let i = 0; i < highlights; i++) {
      const locator = {
        v: 1,
        kind: 'range',
        epub: { cfi: `epubcfi(/6/6!/4/14,/1:${i},/1:${i + 1})` },
        pdf: null,
        progression: 0.18,
        chapter: 'Chapter 3',
        quote: { exact: `Highlight ${i + 1}`, prefix: '', suffix: '' },
      };
      await demo.saveAnnotation(
        highlightOnPhone(
          book.id,
          locator,
          `Highlight ${i + 1}`,
          1 + (i % 5),
          i < notes ? `Note ${i + 1}` : null,
        ),
      );
    }
    expect((await demo.annotations(book.id)).filter((a) => a.kind === 'highlight')).toHaveLength(highlights);
  },
);

When('I choose {string} on {string} in the browser', async ({ world }, action: string, title: string) => {
  expect(action).toBe('Delete');
  const book = await demo.book(title);
  await openLibrary(world);
  await chooseBookAction(world.page, book.id, 'Delete');
  await expect(world.page.getByTestId('delete-dialog')).toBeVisible();
});

Then('I see {string}', async ({ world }, text: string) => {
  await expect(world.page.getByTestId('delete-impact')).toHaveText(text);
});

Then(
  'I see the buttons {string}, {string} and {string}',
  async ({ world }, first: string, second: string, third: string) => {
    const dialog = world.page.getByTestId('delete-dialog');
    await expect(dialog.getByTestId('delete-export-first')).toHaveText(first);
    await expect(dialog.getByTestId('delete-confirm')).toHaveText(second);
    await expect(dialog.getByTestId('delete-cancel')).toHaveText(third);
  },
);

Then('the phone no longer shows {string}', async ({}, title: string) => {
  await expect.poll(async () => (await demo.library()).map((b) => b.title)).not.toContain(title);
});

// --- server settings and stop ---

When(
  'I set the idle timeout to {int} minutes and the device limit to {int} in the browser',
  async ({ world }, minutes: number, limit: number) => {
    await world.page.goto('/#/server');
    await world.page.getByTestId('server-idle-timeout').fill(String(minutes));
    await world.page.getByTestId('server-max-clients').fill(String(limit));
    await world.page.getByTestId('server-settings-save').click();
    t3(world).settings = { idleTimeoutMin: minutes, maxClients: limit };
  },
);

Then('the phone shows the same settings', async ({ world }) => {
  const want = t3(world).settings!;
  await expect
    .poll(async () => {
      const s = await demo.serverSettings();
      return { idleTimeoutMin: s.idleTimeoutMin, maxClients: s.maxClients };
    })
    .toEqual(want);
});

When('I choose {string} in the browser and confirm', async ({ world }, what: string) => {
  expect(what).toBe('Stop server');
  await world.page.goto('/#/server');
  await world.page.getByTestId('server-stop').click();
  await world.page.getByTestId('server-stop-confirm').click();
});

Then('the server stops', async () => {
  await expect
    .poll(
      async () =>
        fetch(`${DEMO_ORIGIN}/__demo/state`).then(
          () => 'up',
          () => 'down',
        ),
      { timeout: 20_000 },
    )
    .toBe('down');
});
