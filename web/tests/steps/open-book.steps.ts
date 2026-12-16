import { statSync } from 'node:fs';
import { join } from 'node:path';
import { expect } from '@playwright/test';
import { fixturesDir } from '../support/fixtures';
import type { ReadingState } from '../../reader/src/host/Host';
import { fixtureById, fixtureByTitle, type FixtureBook } from '../support/fixtures';
import { Given, Then, When, type World } from '../support/world';

function pdfState(book: FixtureBook, page: number): ReadingState {
  const total = book.pages ?? 240;
  const progression = (page - 1) / total;
  return {
    bookId: book.id,
    locator: { v: 1, kind: 'position', epub: null, pdf: { page }, progression },
    progression,
    status: 'reading',
  };
}

async function openPdfAt(world: World, title: string, page: number): Promise<void> {
  const book = fixtureByTitle(title);
  await world.open(book, pdfState(book, page));
  await expect(world.page.getByTestId('progress-text')).toHaveText(`Page ${page} of ${book.pages}`);
}

async function openAndWait(world: World, title: string): Promise<void> {
  await world.open(fixtureByTitle(title));
  await world.waitUntilShown();
}

Given('the EPUB {string} has never been opened', async ({ world }, title: string) => {
  world.book = fixtureByTitle(title);
});

Given(
  'the PDF {string} with {int} pages has never been opened',
  async ({ world }, title: string, pages: number) => {
    world.book = fixtureByTitle(title);
    expect(world.book.pages).toBe(pages);
  },
);

Given('the PDF {string} contains only scanned images', async ({ world }, title: string) => {
  world.book = fixtureByTitle(title);
});

Given('I am reading the PDF {string} at page {int}', async ({ world }, title: string, page: number) =>
  openPdfAt(world, title, page),
);

Given('I am reading {string} at page {int}', async ({ world }, title: string, page: number) =>
  openPdfAt(world, title, page),
);

Given('I am reading the EPUB {string}', async ({ world }, title: string) => openAndWait(world, title));

Given('I am reading {string}', async ({ world }, title: string) => openAndWait(world, title));

Given('a PDF of 250 MB with 900 pages', async ({ world }) => {
  world.book = fixtureById('large');
  // Warm up the dev server so its first-load transforms do not count against the 3 s budget.
  await world.page.goto('/');
  await world.clearStaticLog();
});

When('I open {string}', async ({ world }, title: string) => {
  await world.open(fixtureByTitle(title));
});

When('I open it', async ({ world }) => {
  const start = Date.now();
  await world.open(world.book!);
  world.openedAt = start;
});

Then('the reader shows page 1', async ({ world }) => {
  await expect(world.page.getByTestId('reader-view')).toBeVisible();
  await expect(world.page.getByTestId('progress-text')).toHaveText(/^Page 1 of \d+$/);
});

Then('the reader shows the start of the first chapter', async ({ world }) => {
  await world.waitUntilShown();
  expect((await world.reader((r) => r.visibleText())).trim()).not.toBe('');
  const locator = await world.reader((r) => r.currentLocator());
  expect(locator?.epub).not.toBeNull();
  expect(locator?.progression).toBeLessThan(0.01);
});

Then('the progress reads {string}', async ({ world }, text: string) => {
  await expect(world.page.getByTestId('progress-text')).toHaveText(text);
});

Then('the progress reads between {int}% and {int}%', async ({ world }, low: number, high: number) => {
  await expect(world.page.getByTestId('progress-text')).toHaveText(/\d+%/);
  const percent = parseInt((await world.progressText()).match(/(\d+)%/)![1], 10);
  expect(percent).toBeGreaterThanOrEqual(low);
  expect(percent).toBeLessThanOrEqual(high);
});

// The budget is for a normal machine. A slow shared CI runner sets TIME_FACTOR (e.g. 2.5): see UI-questions.md "CI timing".
const TIME_FACTOR = Number(process.env.TIME_FACTOR ?? '1') || 1;

Then('page 1 is shown within {int} seconds', async ({ world }, seconds: number) => {
  const budget = seconds * 1000 * TIME_FACTOR;
  await expect(world.page.getByTestId('progress-text')).toHaveText('Page 1 of 900', {
    timeout: budget,
  });
  expect(Date.now() - world.openedAt).toBeLessThan(budget);
});

Then('the reader has requested less than {int}% of the file', async ({ world }, percent: number) => {
  const file = world.book!.file;
  const log = (await world.staticLog()).filter((e) => e.path === `/${file}`);
  expect(log.length).toBeGreaterThan(0);
  const bytes = log.reduce((sum, e) => sum + e.bytesSent, 0);
  const size = statSync(join(fixturesDir, file)).size;
  expect(size).toBeGreaterThan(200 * 1024 * 1024);
  expect(bytes).toBeLessThan((size * percent) / 100);
});
