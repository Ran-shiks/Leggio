/** US-3.16: the reading area fits the PC screen. Hooks: the design notes, section US-3.16. */
import { devices, expect } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { DEMO_ORIGIN } from '../support/t3-ports';
import { enterAsAdmin, openBookInBrowser, t3 } from '../support/t3-browser';
import {
  READING_WIDTH_KEY,
  TOLERANCE_POINTS,
  MIN_COLUMN_PX,
  boxOf,
  chooseReadingWidth,
  columnWidth,
} from '../support/t3-reading-area';
import { fixtureByTitle } from '../support/fixtures';
import { Given, Then, When, test, type World } from '../support/world';
import { createBdd } from 'playwright-bdd';

/** The story has no "the server is running" background: start from a clean demo server and its code. */
const { Before } = createBdd(test);
Before({ tags: '@US-3.16' }, async ({ world }) => {
  t3(world).code = (await demo.reset()).code;
});

const widthBefore = new WeakMap<World, number>();

async function openAt(world: World, title: string, width: number, height: number, pdf: boolean) {
  await world.page.setViewportSize({ width, height });
  await enterAsAdmin(world, 'Laptop');
  await openBookInBrowser(world, title);
  if (pdf) expect(fixtureByTitle(title).format).toBe('pdf');
}

Given(
  '{string} is open in a browser connected as the admin at {int} x {int}',
  async ({ world }, title: string, w: number, h: number) => openAt(world, title, w, h, false),
);

Given(
  'the PDF {string} is open in a browser connected as the admin at {int} x {int}',
  async ({ world }, title: string, w: number, h: number) => openAt(world, title, w, h, true),
);

Given('the view is {string}', async ({ world }, view: string) => {
  const id = view === 'Margin notes' ? 'view-margin' : 'view-list';
  await world.page.getByTestId(id).click();
  await expect(world.page.getByTestId(id)).toHaveAttribute('aria-pressed', 'true');
});

Given('{string} is open in the reader on a touch screen', async ({ world, browser }, title: string) => {
  const context = await browser.newContext({
    ...devices['Pixel 7'],
    baseURL: DEMO_ORIGIN,
    acceptDownloads: true,
  });
  world.page = await context.newPage();
  await enterAsAdmin(world, 'Phone');
  await openBookInBrowser(world, title);
});

Then(
  'the reading column is between {int} and {int} pixels wide',
  async ({ world }, min: number, max: number) => {
    const w = await columnWidth(world.page);
    widthBefore.set(world, w);
    expect(w).toBeGreaterThanOrEqual(min);
    expect(w).toBeLessThanOrEqual(max);
  },
);

When('I resize the window to {int} x {int}', async ({ world }, w: number, h: number) => {
  await world.page.setViewportSize({ width: w, height: h });
});

Then('the reading column is wider than before', async ({ world }) => {
  const before = widthBefore.get(world)!;
  await expect.poll(() => columnWidth(world.page)).toBeGreaterThan(before + 20);
});

Then('the reading column is at least {int}% of the window width', async ({ world }, percent: number) => {
  const window = world.page.viewportSize()!.width;
  expect(await columnWidth(world.page)).toBeGreaterThanOrEqual((window * percent) / 100 - 1);
});

When('I choose the reading width {string}', async ({ world }, name: string) => {
  await chooseReadingWidth(world.page, name);
});

Then(
  'the reading column width is about {int}% of the space available for the book',
  async ({ world }, share: number) => {
    const page = world.page;
    // The column settles after the new width is applied (the book re-flows).
    await expect
      .poll(async () => {
        const available = (await boxOf(page, 'available-area')).width;
        const w = await columnWidth(page);
        return (
          Math.abs(w - Math.max(MIN_COLUMN_PX, (available * share) / 100)) <=
          (available * TOLERANCE_POINTS) / 100
        );
      })
      .toBe(true);
  },
);

Then('the choice is remembered after reloading the page', async ({ world }) => {
  const page = world.page;
  const before = await columnWidth(page);
  const stored = await page.evaluate((k) => localStorage.getItem(k), READING_WIDTH_KEY);
  expect(stored, `localStorage "${READING_WIDTH_KEY}"`).not.toBeNull();
  await page.reload();
  await world.waitUntilShown();
  await expect.poll(() => columnWidth(page)).toBeGreaterThan(before - 3);
  expect(Math.abs((await columnWidth(page)) - before)).toBeLessThanOrEqual(3);
});

Then('the page is as wide as the reading column', async ({ world }) => {
  await expect
    .poll(async () => {
      const column = await boxOf(world.page, 'reading-column');
      const pdfPage = await boxOf(world.page, 'pdf-page');
      return Math.abs(pdfPage.width - column.width);
    })
    .toBeLessThanOrEqual(24); // a scrollbar may take a little
});

Then('the whole page height is visible without scrolling', async ({ world }) => {
  await expect
    .poll(async () => {
      const view = await boxOf(world.page, 'reader-view');
      const pdfPage = await boxOf(world.page, 'pdf-page');
      return pdfPage.y >= view.y - 1 && pdfPage.y + pdfPage.height <= view.y + view.height + 1;
    })
    .toBe(true);
});

Then('the notes column does not overlap the text', async ({ world }) => {
  const notes = await boxOf(world.page, 'margin-notes-column');
  const column = await boxOf(world.page, 'reading-column');
  const apart = notes.x >= column.x + column.width - 1 || notes.x + notes.width <= column.x + 1;
  expect(apart, 'the notes column overlaps the reading column').toBe(true);
});

Then('the notes column is fully inside the window', async ({ world }) => {
  const notes = await boxOf(world.page, 'margin-notes-column');
  const { width, height } = world.page.viewportSize()!;
  expect(notes.x).toBeGreaterThanOrEqual(-1);
  expect(notes.x + notes.width).toBeLessThanOrEqual(width + 1);
  expect(notes.y + notes.height).toBeLessThanOrEqual(height + 1);
});

Then('the reading column fills the screen width as before', async ({ world }) => {
  const { width } = world.page.viewportSize()!;
  const column = await boxOf(world.page, 'reading-column');
  expect(Math.abs(column.width - width)).toBeLessThanOrEqual(2);
});

Then('there is no reading width setting', async ({ world }) => {
  const button = world.page.getByTestId('settings-button');
  if (await button.isVisible()) await button.click();
  await expect(world.page.getByTestId('reading-width')).toHaveCount(0);
});
