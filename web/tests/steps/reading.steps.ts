import { expect } from '@playwright/test';
import type { Locator } from '../../reader/src/host/Host';
import { fixtureByTitle } from '../support/fixtures';
import { Given, Then, When, type World } from '../support/world';

/** Value at a dotted path such as "epub.cfi"; undefined when any step is missing or null. */
function valueAt(locator: unknown, path: string): unknown {
  return path
    .split('.')
    .reduce<unknown>((o, k) => (o == null ? undefined : (o as Record<string, unknown>)[k]), locator);
}

async function lastSavedLocator(world: World): Promise<Locator> {
  await expect.poll(async () => (await world.savedCalls()).length).toBeGreaterThan(0);
  return (await world.savedCalls()).at(-1)!.payload.locator!;
}

When('I go to the next page', async ({ world }) => {
  world.savesBeforeTurn = (await world.savedCalls()).length;
  await world.page.getByTestId('next-page').click();
});

When('I go to the previous page', async ({ world }) => {
  await world.page.getByTestId('prev-page').click();
});

When(
  'I move to a point {int}% through the book, in chapter {int}',
  async ({ world }, percent: number, chapter: number) => {
    // The fixture is built so that this point of the book lies in the given chapter.
    world.expectedChapter = chapter;
    await world.reader((r, f) => r.goToFraction(f), percent / 100);
  },
);

Given(
  'I am reading {string} with the sentence {string} at the top of the page',
  async ({ world }, title: string, sentence: string) => {
    await world.open(fixtureByTitle(title));
    await world.waitUntilShown();
    // Scan the book until the sentence is on the page shown; the reader saves the position on each move.
    let found = false;
    for (let f = 0; f <= 1 && !found; f += 0.005) {
      await world.reader((r, x) => r.goToFraction(x), f);
      found = (await world.reader((r) => r.visibleText())).includes(sentence);
    }
    expect(found, `the sentence "${sentence}" was not found anywhere in the book`).toBe(true);
    await lastSavedLocator(world);
  },
);

When('I close the book and open it again', async ({ world }) => {
  await world.reopen();
  await world.waitUntilShown();
});

Then('the sentence {string} is on the page shown', async ({ world }, sentence: string) => {
  await expect.poll(() => world.reader((r) => r.visibleText())).toContain(sentence);
});

Then('the host has received a saved position within {int} second', async ({ world }, seconds: number) => {
  await expect
    .poll(async () => (await world.savedCalls()).length, { timeout: seconds * 1000 })
    .toBeGreaterThan(world.savesBeforeTurn);
});

Then(
  'the saved locator has {string} equal to {int} and {string} equal to {string}',
  async ({ world }, k1: string, v1: number, k2: string, v2: string) => {
    const locator = await lastSavedLocator(world);
    expect(valueAt(locator, k1)).toBe(v1);
    expect(valueAt(locator, k2)).toBe(v2);
  },
);

Then(
  'the saved locator has an {string} value and no {string} value',
  async ({ world }, present: string, absent: string) => {
    const locator = await lastSavedLocator(world);
    expect(valueAt(locator, present)).toEqual(expect.any(String));
    expect(valueAt(locator, absent) ?? null).toBeNull();
  },
);

Then(
  'the saved locator has a {string} between {int} and {int}',
  async ({ world }, key: string, low: number, high: number) => {
    const value = valueAt(await lastSavedLocator(world), key) as number;
    expect(value).toBeGreaterThanOrEqual(low);
    expect(value).toBeLessThanOrEqual(high);
  },
);
