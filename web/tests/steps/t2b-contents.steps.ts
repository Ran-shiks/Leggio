import { expect, type Page } from '@playwright/test';
import { fixtureByTitle } from '../support/fixtures';
import { exactly, SCANNED_50 } from '../support/t2b-support';
import { Given, Then, When } from '../support/world';

async function openToc(page: Page): Promise<void> {
  if (!(await page.getByTestId('toc-panel').isVisible())) await page.getByTestId('toc-button').click();
  await expect(page.getByTestId('toc-panel')).toBeVisible();
}

function tocLabel(page: Page, label: string) {
  return page
    .getByTestId('toc-panel')
    .getByTestId('toc-label')
    .filter({ hasText: exactly(label) });
}

/** The toc-entry element that owns the label. */
function entryOf(label: ReturnType<typeof tocLabel>) {
  return label.first().locator('xpath=ancestor::*[@data-testid="toc-entry"][1]');
}

Given(
  'an EPUB whose table of contents has {string} containing {string} and {string}',
  async ({ world }, part: string, a: string, b: string) => {
    expect([part, a, b]).toEqual(['Part One', 'Chapter 1', 'Chapter 2']); // the nested TOC of dracula.epub
    await world.open(fixtureByTitle('Dracula'));
    await world.waitUntilShown();
  },
);

Given('I am reading {string} in {string}', async ({ world }, title: string, chapter: string) => {
  expect(chapter).toBe('Chapter 7'); // chapter 7 lies at about 35%-75% of the fixture
  await world.open(fixtureByTitle(title));
  await world.waitUntilShown();
  await world.reader((r, f) => r.goToFraction(f), 0.55);
  await expect(world.page.getByTestId('progress-text')).toContainText(chapter);
});

Given(
  'the PDF {string} has an outline with {string} on page {int}',
  async ({ world }, title: string, entry: string, page: number) => {
    expect([entry, page]).toEqual(['Part One', 11]); // the outline of thinking-in-systems.pdf
    await world.open(fixtureByTitle(title));
    await world.waitUntilShown();
    await expect(world.page.getByTestId('progress-text')).toHaveText('Page 1 of 240');
  },
);

Given('the PDF {string} has no outline and {int} pages', async ({ world }, title: string, pages: number) => {
  expect(title).toBe('scanned.pdf');
  expect(SCANNED_50.pages).toBe(pages);
  await world.open(SCANNED_50);
  await world.waitUntilShown();
  await expect(world.page.getByTestId('progress-text')).toHaveText(`Page 1 of ${pages}`);
});

Given(
  'I have been reading {string} for at least {int} pages',
  async ({ world }, title: string, pages: number) => {
    await world.open(fixtureByTitle(title));
    await world.waitUntilShown();
    for (let i = 0; i < pages; i++) await world.page.getByTestId('next-page').click();
  },
);

When('I open the table of contents', async ({ world }) => {
  await openToc(world.page);
});

When('I open the table of contents and choose {string}', async ({ world }, label: string) => {
  await openToc(world.page);
  await tocLabel(world.page, label).first().click();
});

Then('the reader shows the start of {string}', async ({ world }, chapter: string) => {
  await expect
    .poll(async () => (await world.reader((r) => r.visibleText())).trim())
    .toMatch(new RegExp(`^${chapter}\\b`));
  await expect(world.page.getByTestId('progress-text')).toContainText(chapter);
});

Then(
  '{string} and {string} are shown inside {string}',
  async ({ world }, a: string, b: string, parent: string) => {
    const part = entryOf(tocLabel(world.page, parent));
    await expect(part).toBeVisible();
    for (const child of [a, b]) {
      await expect(
        part
          .getByTestId('toc-children')
          .getByTestId('toc-label')
          .filter({ hasText: exactly(child) }),
      ).toBeVisible();
    }
    // The children are not also listed as top-level entries.
    await expect(
      world.page
        .getByTestId('toc-panel')
        .getByTestId('toc-label')
        .filter({ hasText: exactly(a) }),
    ).toHaveCount(1);
  },
);

Then('{string} is marked as the current chapter', async ({ world }, chapter: string) => {
  await expect(entryOf(tocLabel(world.page, chapter))).toHaveAttribute('data-current', 'true');
  await expect(world.page.getByTestId('toc-panel').locator('[data-current="true"]')).toHaveCount(1);
});

Then('I can type a page number between {int} and {int}', async ({ world }, low: number, high: number) => {
  const input = world.page.getByTestId('toc-goto-input');
  await expect(input).toBeVisible();
  await expect(input).toHaveAttribute('type', 'number');
  await expect(input).toHaveAttribute('min', String(low));
  await expect(input).toHaveAttribute('max', String(high));
  await expect(world.page.getByTestId('toc-entry')).toHaveCount(0);
});

When('I type {int}', async ({ world }, page: number) => {
  const input = world.page.getByTestId('toc-goto-input');
  await input.fill(String(page));
  await input.press('Enter');
});

When('I look at the progress', async ({ world }) => {
  await expect(world.page.getByTestId('progress-text')).toBeVisible();
});

Then(
  'it shows the time left in the chapter, rounded to the minute, for example {string}',
  async ({ world }, example: string) => {
    expect(example).toMatch(/^\d+ min left in chapter$/);
    const left = world.page.getByTestId('time-left');
    await expect(left).toHaveText(/^[1-9]\d* min left in chapter$/);
    const minutes = parseInt((await left.textContent())!, 10);
    expect(minutes).toBeLessThanOrEqual(15); // the longest fixture chapter takes about 10 minutes
  },
);
