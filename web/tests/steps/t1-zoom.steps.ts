/** US-1.17: zooming with two fingers on a touch screen (real two-finger touch events through CDP). */
import { expect, type CDPSession } from '@playwright/test';
import { norm, paragraphStyle, t2b } from '../support/t2b-support';
import { Given, Then, When, type World } from '../support/world';
import { openOnTouchScreen } from './t1-swipe.steps';

interface Before {
  zoom: number;
  fontPx: number;
  text: string;
  previousZoom: number;
}
const state = new WeakMap<World, Before>();

const zoomOf = async (world: World) =>
  Number(await world.page.getByTestId('reader-view').getAttribute('data-zoom'));
const fontPx = async (world: World) => (await paragraphStyle(world.page))?.fontSizePx ?? 0;
const text = async (world: World) => (await world.reader((r) => r.visibleText())).replace(/\s+/g, ' ').trim();

async function remember(world: World, epub: boolean): Promise<void> {
  state.set(world, {
    zoom: epub ? 0 : await zoomOf(world),
    fontPx: epub ? await fontPx(world) : 0,
    text: epub ? await text(world) : '',
    previousZoom: 0,
  });
}

Given(
  'the PDF {string} is open in the reader on a touch screen',
  async ({ world, browser }, title: string) => {
    await openOnTouchScreen(world, browser, title, 1);
    await remember(world, false);
  },
);

Given(
  'the PDF {string} is open in the reader on a touch screen at {int}% zoom',
  async ({ world, browser }, title: string, zoom: number) => {
    await openOnTouchScreen(world, browser, title, 1, { pdfZoomPercent: zoom });
    await expect(world.page.getByTestId('reader-view')).toHaveAttribute('data-zoom', String(zoom));
    await remember(world, false);
  },
);

Given('{string} is open in the reader on a touch screen', async ({ world, browser }, title: string) => {
  await openOnTouchScreen(world, browser, title, 1);
  await expect.poll(() => fontPx(world)).toBeGreaterThan(0);
  await remember(world, true);
  // The passage the existing step 'the reading position stays on the same passage' looks for.
  t2b(world).anchor = norm(state.get(world)!.text).slice(0, 30);
});

/** Two fingers (ids 1 and 2) centred on the page, `from` px apart, moving to `to` px apart in 12 steps. */
async function pinch(world: World, from: number, to: number): Promise<void> {
  const { width, height } = world.page.viewportSize()!;
  const cx = width / 2;
  const cy = height / 2;
  const cdp: CDPSession = await world.page.context().newCDPSession(world.page);
  const points = (gap: number) => [
    { x: cx - gap / 2, y: cy, id: 1 },
    { x: cx + gap / 2, y: cy, id: 2 },
  ];
  expect(Math.abs(to - from)).toBeGreaterThanOrEqual(60);
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: points(from) });
  const steps = 12;
  for (let i = 1; i <= steps; i++)
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchMove',
      touchPoints: points(from + ((to - from) * i) / steps),
    });
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
  await cdp.detach();
}

When('I pinch out', async ({ world }) => pinch(world, 100, 320));
When('I pinch in', async ({ world }) => pinch(world, 320, 100));

When('I tap the zoom in button', async ({ world }) => {
  const b = state.get(world)!;
  b.previousZoom = await zoomOf(world);
  await world.page.getByTestId('zoom-in-button').tap();
});

When('I tap the zoom out button', async ({ world }) => {
  const b = state.get(world)!;
  b.zoom = await zoomOf(world); // the "higher than before" value
  await world.page.getByTestId('zoom-out-button').tap();
});

/** The browser's own page zoom (visual viewport scale) must stay untouched: the reader handles the pinch. */
const pageScale = (world: World) => world.page.evaluate(() => window.visualViewport?.scale ?? 1);

Then('the zoom is higher than before', async ({ world }) => {
  const b = state.get(world)!;
  const start = b.previousZoom || b.zoom;
  await expect.poll(() => zoomOf(world)).toBeGreaterThan(start);
  expect(await pageScale(world)).toBe(1);
});

Then('the zoom is lower than before', async ({ world }) => {
  const b = state.get(world)!;
  await expect.poll(() => zoomOf(world)).toBeLessThan(b.zoom);
  expect(await pageScale(world)).toBe(1);
});

Then('the zoom is never above {int}%', async ({ world }, max: number) => {
  expect(await zoomOf(world)).toBeLessThanOrEqual(max);
});

Then('the zoom is never below {int}%', async ({ world }, min: number) => {
  expect(await zoomOf(world)).toBeGreaterThanOrEqual(min);
});

Then('the zoom is back to the previous value', async ({ world }) => {
  const b = state.get(world)!;
  await expect.poll(() => zoomOf(world)).toBe(b.previousZoom);
});

Then('the text size is larger than before', async ({ world }) => {
  const b = state.get(world)!;
  await expect.poll(() => fontPx(world)).toBeGreaterThan(b.fontPx);
  expect(await pageScale(world)).toBe(1);
});

// --- bookmarks one tap away (phone-sized screen) ---

const bookmarked = new WeakMap<World, number>();

When('I open the annotations panel on a touch screen', async ({ world }) => {
  bookmarked.set(world, (await world.reader((r) => r.currentLocator()))?.progression ?? 0);
  await world.page.setViewportSize({ width: 412, height: 915 }); // Pixel 7 sized
  // Read on elsewhere, so that going back to the bookmark is observable.
  await world.reader((r, x: number) => r.goToFraction(x), 0.8);
  await expect
    .poll(async () => (await world.reader((r) => r.currentLocator()))?.progression ?? 0)
    .toBeGreaterThan(bookmarked.get(world)! + 0.2);
  await world.page.getByTestId('annotations-button').click();
  await expect(world.page.getByTestId('annotations-panel')).toBeVisible();
});

const bookmarksFilter = (world: World) =>
  world.page.getByTestId('annotations-panel').getByRole('button', { name: 'Bookmarks', exact: true });

Then('the {string} filter is visible', async ({ world }, _name: string) => {
  await expect(bookmarksFilter(world)).toBeVisible();
});

When('I choose the {string} filter and tap the bookmark', async ({ world }, _name: string) => {
  await bookmarksFilter(world).click();
  await world.page
    .getByTestId('annotations-panel')
    .locator('[data-testid="annotation-entry"][data-kind="bookmark"]')
    .first()
    .click();
});

Then('the reader goes to the bookmarked page', async ({ world }) => {
  const target = bookmarked.get(world)!;
  await expect
    .poll(async () => (await world.reader((r) => r.currentLocator()))?.progression ?? 1, { timeout: 8000 })
    .toBeLessThan(target + 0.05);
  expect((await world.reader((r) => r.currentLocator()))?.progression ?? 0).toBeGreaterThan(target - 0.05);
});
