/** US-5.01 (web): the reader keeps working when the phone is out of reach, queues changes and sends them later. */
import { expect } from '@playwright/test';
import { createBdd } from 'playwright-bdd';
import { expectHighlighted, highlightQuote, reader } from '../support/t2-annotations';
import { demo } from '../support/t3-demo';
import { readerPercent } from '../support/t3-browser';
import { closeExtras, demoT5, openDraculaAsAdmin, queuedOps, t5, waitFor } from '../support/t5-support';
import { hasActed } from '../support/t2-when';
import { When } from '../support/t2-when';
import { Given, test, Then, type World } from '../support/world';

const { After } = createBdd(test);
After(async ({ world }) => closeExtras(world));

const BANNER = 'Phone not reachable – changes will be saved when it comes back';

Given('{string} is open in a browser connected as the admin', async ({ world }, title: string) => {
  expect(title).toBe('Dracula');
  await openDraculaAsAdmin(world);
});

async function unreachable(world: World): Promise<void> {
  await demoT5.setReachable(false);
  await expect(world.page.getByTestId('offline-banner')).toBeVisible(waitFor(5));
}

Given('the server is unreachable', async ({ world }) => unreachable(world));

When('the server becomes unreachable', async ({ world }) => {
  await demoT5.setReachable(false);
  t5(world).percent = undefined;
});

Then('I see the banner {string}', async ({ world }, text: string) => {
  expect(text).toBe(BANNER);
  const banner = world.page.getByTestId('offline-banner');
  await expect(banner).toBeVisible(waitFor(5));
  await expect(banner).toHaveText(text);
});

Then('I can still turn the pages of {string}', async ({ world }, title: string) => {
  expect(world.book?.title).toBe(title);
  const before = await reader(world, (r) => r.visibleText());
  await reader(world, (r, f: number) => r.goToFraction(f), 0.3);
  await expect.poll(() => reader(world, (r) => r.visibleText())).not.toBe(before);
  await expect(world.page.getByTestId('reader-view')).toBeVisible();
});

When(
  'I highlight {string} with colour {int} and move to {int}%',
  async ({ world }, quote: string, colour: number, percent: number) => {
    const s = t5(world);
    s.quote = quote;
    s.colour = colour;
    await highlightQuote(world, quote, colour);
    await reader(world, (r, f: number) => r.goToFraction(f), percent / 100);
    await expect
      .poll(async () => Math.abs(readerPercent(await world.progressText()) - percent), { timeout: 5000 })
      .toBeLessThanOrEqual(2);
    s.percent = readerPercent(await world.progressText());
  },
);

async function expectWaiting(world: World, count: number): Promise<void> {
  await expect.poll(async () => (await queuedOps(world.page)).length, waitFor(5)).toBe(count);
  if (count === 2) {
    await expect
      .poll(async () => (await queuedOps(world.page)).map((o) => o.type).sort(), waitFor(5))
      .toEqual(['annotation.upsert', 'state.put']);
  }
  await expect(world.page.getByTestId('queued-changes')).toHaveAttribute('data-count', String(count));
  await expect(world.page.getByTestId('queued-changes')).toHaveText(`${count} changes waiting`);
}

/** After a When it checks the queue; as a Given it prepares the story (phone away, highlight, move to 45%). */
Then('the browser keeps {int} changes waiting', async ({ world }, count: number) => {
  if (hasActed(world)) return expectWaiting(world, count);
  const quote = 'The castle is a veritable prison';
  await unreachable(world);
  await highlightQuote(world, quote, 2);
  Object.assign(t5(world), { quote, colour: 2 });
  await reader(world, (r, f: number) => r.goToFraction(f), 0.45);
  await expect
    .poll(async () => Math.abs(readerPercent(await world.progressText()) - 45), { timeout: 5000 })
    .toBeLessThanOrEqual(2);
  await expectWaiting(world, count);
});

Then('the highlight is shown on the page', async ({ world }) => {
  const s = t5(world);
  await expectHighlighted(world, s.quote!, s.colour);
});

When('the server is reachable again', async ({ world }) => {
  void world;
  await demoT5.setReachable(true);
});

Then('the changes are sent in one sync request', async () => {
  await expect.poll(async () => (await demoT5.syncRequests()).map((r) => r.length), waitFor(15)).toEqual([2]);
});

Then('the phone shows the highlight and the position {int}%', async ({ world }, percent: number) => {
  const s = t5(world);
  const book = s.book!;
  await expect
    .poll(async () => {
      const list = await demo.annotations(book.id);
      return list.some((a) => a.quote === s.quote && a.color === s.colour && a.deletedAt === null);
    }, waitFor(5))
    .toBe(true);
  await expect
    .poll(async () => Math.abs(((await demo.book('Dracula')).progression ?? 0) * 100 - percent), waitFor(5))
    .toBeLessThanOrEqual(3);
});

Then('the banner disappears', async ({ world }) => {
  await expect(world.page.getByTestId('offline-banner')).toBeHidden(waitFor(15));
  await expect(world.page.getByTestId('sync-status')).toHaveAttribute('data-state', 'synced', waitFor(5));
  expect(await queuedOps(world.page)).toEqual([]);
});

When(
  'I close the tab, the server comes back and I open Leggio again in the same browser',
  async ({ world }) => {
    const book = t5(world).book!;
    const context = world.page.context();
    await world.page.close();
    await demoT5.setReachable(true);
    world.page = await context.newPage();
    await world.page.goto(`/reader/?book=${book.id}`);
    await world.waitUntilShown();
  },
);

Then('the {int} changes are sent', async ({ world }, count: number) => {
  await expect
    .poll(async () => (await demoT5.syncRequests()).map((r) => r.length), waitFor(15))
    .toEqual([count]);
  await expect.poll(async () => (await queuedOps(world.page)).length, waitFor(5)).toBe(0);
  await expect(world.page.getByTestId('offline-banner')).toBeHidden(waitFor(5));
});
