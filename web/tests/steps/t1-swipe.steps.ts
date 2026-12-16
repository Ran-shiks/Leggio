/** US-1.15: turning pages by swiping, on a touch screen in paged mode (real touch events through CDP). */
import { devices, expect, type Browser, type CDPSession } from '@playwright/test';
import { fixtureByTitle } from '../support/fixtures';
import { READER_ORIGIN } from '../support/ports';
import { seedSettings } from '../support/t2b-support';
import { DEFAULT_SETTINGS, type ReaderSettings } from '../../reader/src/host/Host';
import { Given, Then, When, type World } from '../support/world';

interface Snapshot {
  text: string;
  progression: number;
}

const before = new WeakMap<World, Snapshot>();

const snapshot = async (world: World): Promise<Snapshot> => ({
  text: (await world.reader((r) => r.visibleText())).replace(/\s+/g, ' ').trim(),
  progression: (await world.reader((r) => r.currentLocator()))?.progression ?? 0,
});

/** A phone-sized context with a touch screen (touch events, coarse pointer), replacing the default page. */
export async function openOnTouchScreen(
  world: World,
  browser: Browser,
  title: string,
  page: number,
  settings?: Partial<ReaderSettings>,
): Promise<void> {
  const context = await browser.newContext({ ...devices['Pixel 7'], baseURL: READER_ORIGIN });
  // The Android WebView swallows touches, so foliate's own touch panning (bound methods #onTouch*) must not
  // turn the page here: only a swipe handler written for this story may do it.
  await context.addInitScript(() => {
    const add = EventTarget.prototype.addEventListener;
    EventTarget.prototype.addEventListener = function (type, listener, options) {
      const name = typeof listener === 'function' ? listener.name : '';
      if (name.startsWith('bound #onTouch')) return;
      return add.call(this, type, listener, options);
    };
  });
  world.page = await context.newPage();
  if (settings) await seedSettings(world.page, { ...DEFAULT_SETTINGS, ...settings });
  await world.open(fixtureByTitle(title));
  await world.waitUntilShown();
  // Reach the page with the page-turn buttons (paged mode is the default reading setting).
  for (let n = 1; n < page; n++) {
    const shown = await snapshot(world);
    await world.page.getByTestId('next-page').click();
    await expect.poll(async () => (await snapshot(world)).progression).toBeGreaterThan(shown.progression);
    await world.page.waitForTimeout(800); // the reader ignores a turn requested while the last one settles
  }
  before.set(world, await snapshot(world));
}

Given(
  '{string} is open in the reader on a touch screen in paged mode',
  async ({ world, browser }, title: string) => openOnTouchScreen(world, browser, title, 1),
);

Given(
  '{string} is open in the reader on a touch screen in paged mode at page {int}',
  async ({ world, browser }, title: string, page: number) => openOnTouchScreen(world, browser, title, page),
);

/** One finger goes down at `from`, moves in small steps to `to` and lifts: a real touch sequence. */
async function drag(world: World, from: [number, number], to: [number, number]): Promise<void> {
  const cdp: CDPSession = await world.page.context().newCDPSession(world.page);
  const send = (type: string, x: number, y: number) =>
    cdp.send('Input.dispatchTouchEvent', {
      type,
      touchPoints: type === 'touchEnd' ? [] : [{ x, y, id: 1 }],
    });
  const steps = 12;
  await send('touchStart', ...from);
  for (let i = 1; i <= steps; i++)
    await send(
      'touchMove',
      from[0] + ((to[0] - from[0]) * i) / steps,
      from[1] + ((to[1] - from[1]) * i) / steps,
    );
  await send('touchEnd', ...to);
  await cdp.detach();
}

/** Gestures run through the middle of the text, clear of the page edges, the buttons and the panels. */
const size = (world: World) => world.page.viewportSize()!;

When('I swipe from right to left', async ({ world }) => {
  const { width: w, height: h } = size(world);
  await drag(world, [w * 0.8, h * 0.5], [w * 0.2, h * 0.5]);
});

When('I swipe from left to right', async ({ world }) => {
  const { width: w, height: h } = size(world);
  await drag(world, [w * 0.2, h * 0.5], [w * 0.8, h * 0.5]);
});

When('I swipe from the bottom to the top', async ({ world }) => {
  const { width: w, height: h } = size(world);
  await drag(world, [w * 0.5, h * 0.8], [w * 0.5, h * 0.3]);
});

When('I drag my finger less than {int} pixels', async ({ world }, pixels: number) => {
  const { width: w, height: h } = size(world);
  await drag(world, [w * 0.5, h * 0.5], [w * 0.5 - (pixels - 15), h * 0.5]);
});

Then('the next page is shown', async ({ world }) => {
  const start = before.get(world)!;
  await expect.poll(async () => (await snapshot(world)).text).not.toBe(start.text);
  expect((await snapshot(world)).progression).toBeGreaterThan(start.progression);
});

Then('the previous page is shown', async ({ world }) => {
  const start = before.get(world)!;
  await expect.poll(async () => (await snapshot(world)).text).not.toBe(start.text);
  expect((await snapshot(world)).progression).toBeLessThan(start.progression);
});

Then('the page does not change', async ({ world }) => {
  const start = before.get(world)!;
  await world.page.waitForTimeout(1200);
  expect(await snapshot(world)).toEqual(start);
});
