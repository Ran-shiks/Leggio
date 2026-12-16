import { expect } from '@playwright/test';
import type { ReadingState } from '../../reader/src/host/Host';
import { fixtureByTitle } from '../support/fixtures';
import {
  chooseColour,
  countInFrames,
  ensureQuoteVisible,
  expectHighlighted,
  highlightFor,
  highlightQuote,
  lastQuote,
  liveHighlightFor,
  menu,
  normalise,
  openAtFraction,
  openBook,
  reader,
  rememberQuote,
  selectQuote,
  storedAnnotations,
  tapHighlight,
} from '../support/t2-annotations';
import { seedAnnotation, seedColour, rangeLocator } from '../support/t2-seed';
import { Given, Then, type World } from '../support/world';
import { hasActed, When } from '../support/t2-when';

function valueAt(o: unknown, path: string): unknown {
  return path
    .split('.')
    .reduce<unknown>((x, k) => (x == null ? undefined : (x as Record<string, unknown>)[k]), o);
}

/** Locator of the annotation the host received last (annotation.upsert), which is "the saved locator". */
async function savedAnnotationLocator(world: World): Promise<unknown> {
  await expect
    .poll(
      async () => (await world.hostCalls()).filter((c) => c.type === ('annotation.upsert' as never)).length,
    )
    .toBeGreaterThan(0);
  const calls = (await world.hostCalls()).filter((c) => c.type === ('annotation.upsert' as never));
  return (calls.at(-1)!.payload as unknown as { annotation: { locator: unknown } }).annotation.locator;
}

// --- reading shortcuts shared with other T2 stories (agent B: reuse, do not redefine) ---

Given('I am reading the EPUB {string} at {int}%', async ({ world }, title: string, percent: number) =>
  openAtFraction(world, title, percent),
);

Given('I am reading {string} at {int}%', async ({ world }, title: string, percent: number) =>
  openAtFraction(world, title, percent),
);

Given('I am reading the PDF {string} that contains only scanned images', async ({ world }, title: string) => {
  const book = fixtureByTitle(title);
  const state: ReadingState = {
    bookId: book.id,
    locator: { v: 1, kind: 'position', epub: null, pdf: { page: 1 }, progression: 0 },
    progression: 0,
    status: 'reading',
  };
  await world.open(book, state);
  await expect(world.page.getByTestId('progress-text')).toHaveText(/^Page 1 of \d+$/);
});

// Shared with US-2.08: when the search panel shows its own message, it must be exactly this one and there are no results.
Then('I see the message {string}', async ({ world }, message: string) => {
  await expect(world.page.getByText(message, { exact: true }).first()).toBeVisible();
  const searchMessage = world.page.getByTestId('search-message');
  if ((await searchMessage.count()) > 0) {
    await expect(searchMessage).toHaveText(message);
    await expect(world.page.getByTestId('search-result')).toHaveCount(0);
  }
});

Then('the text {string} is on the page shown', async ({ world }, quote: string) => {
  await expect.poll(async () => normalise(await reader(world, (r) => r.visibleText()))).toContain(quote);
});

// --- selecting and highlighting ---

When('I select the text {string}', async ({ world }, quote: string) => selectQuote(world, quote));

When('I select some text', async ({ world }) => {
  const words = normalise(await reader(world, (r) => r.visibleText())).split(' ');
  await selectQuote(world, words.slice(10, 14).join(' '));
});

When('I choose colour {int}', async ({ world }, colour: number) => chooseColour(world, colour));

When('I try to select text', async ({ world }) => {
  const box = (await world.page.getByTestId('reader-view').boundingBox())!;
  const x = box.x + box.width / 2;
  const y = box.y + box.height / 2;
  await world.page.mouse.move(x - 100, y);
  await world.page.mouse.down();
  await world.page.mouse.move(x + 100, y, { steps: 5 });
  await world.page.mouse.up();
});

When('I highlight the text {string} with colour {int}', async ({ world }, quote: string, colour: number) =>
  highlightQuote(world, quote, colour),
);

Then(
  'the text {string} is highlighted with colour {int}',
  async ({ world }, quote: string, colour: number) => {
    rememberQuote(world, quote);
    // Used as a Given (no When yet) it creates the highlight through the UI; afterwards it only checks.
    if (!world.book) await openBook(world, 'Dracula');
    if (!hasActed(world) && !(await liveHighlightFor(world, quote)))
      await highlightQuote(world, quote, colour);
    await expectHighlighted(world, quote, colour);
  },
);

Then(
  'exactly the text {string} is highlighted with colour {int}',
  async ({ world }, quote: string, colour: number) => expectHighlighted(world, quote, colour),
);

Then('exactly the text {string} is highlighted', async ({ world }, quote: string) =>
  expectHighlighted(world, quote),
);

Then('the text {string} is not highlighted', async ({ world }, quote: string) => {
  await ensureQuoteVisible(world, quote);
  await expect
    .poll(async () =>
      (await reader(world, (r) => r.highlights())).some((h) => normalise(h.text).includes(quote)),
    )
    .toBe(false);
  expect(await countInFrames(world, '[data-testid^="highlight-"]')).toBe(0);
});

Then(
  'the host has saved a highlight with colour {int} and the quote {string}',
  async ({ world }, colour: number, quote: string) => {
    const saved = await highlightFor(world, quote);
    expect(saved.color).toBe(colour);
    expect(saved.kind).toBe('highlight');
  },
);

Then('the host has marked the highlight as deleted', async ({ world }) => {
  const quote = lastQuote(world);
  await expect
    .poll(async () => (await storedAnnotations(world)).some((a) => a.quote === quote && a.deletedAt !== null))
    .toBe(true);
  expect(await liveHighlightFor(world, quote)).toBeUndefined();
});

// --- the locator of the saved annotation ---

Then('the saved locator has {string} equal to {string}', async ({ world }, key: string, value: string) => {
  expect(valueAt(await savedAnnotationLocator(world), key)).toBe(value);
});

Then('the saved locator has a {string} equal to {string}', async ({ world }, key: string, value: string) => {
  expect(valueAt(await savedAnnotationLocator(world), key)).toBe(value);
});

Then('the saved locator has a {string} equal to {int}', async ({ world }, key: string, value: number) => {
  expect(valueAt(await savedAnnotationLocator(world), key)).toBe(value);
});

Then('the saved locator has an {string} value', async ({ world }, key: string) => {
  expect(valueAt(await savedAnnotationLocator(world), key)).toEqual(expect.any(String));
});

// --- changing and deleting an existing highlight ---

When('I tap the highlight and choose colour {int}', async ({ world }, colour: number) => {
  await tapHighlight(world, lastQuote(world));
  await chooseColour(world, colour);
});

When('I tap the highlight and choose {string}', async ({ world }, action: string) => {
  await tapHighlight(world, lastQuote(world));
  await menu(world).getByRole('button', { name: action, exact: true }).click();
});

When('I close the book and open it again at the same page', async ({ world }) => {
  const annotations = await storedAnnotations(world);
  const colors = await world.page.evaluate(
    () =>
      (window as unknown as { __leggio: { host: { colors: Record<number, string> } } }).__leggio.host.colors,
  );
  const book = world.book!;
  const locator = await reader(world, (r) => r.currentLocator());
  const state: ReadingState = {
    bookId: book.id,
    locator,
    progression: locator?.progression ?? 0,
    status: 'reading',
  };
  const context = world.page.context();
  await world.page.close();
  world.page = await context.newPage();
  world['watch'](world.page);
  await world.page.addInitScript(
    (extra) => {
      let value: unknown;
      Object.defineProperty(window, '__leggioSeed', {
        configurable: true,
        get: () => value,
        set: (s: object) => (value = { ...s, ...extra }),
      });
    },
    { annotations, colors },
  );
  await world.open(book, state);
  await world.waitUntilShown();
});

// --- US-2.02: colour names ---

Given('colour {int} is named {string}', async ({ world }, colour: number, name: string) =>
  seedColour(world, colour, name),
);

Then(
  'the colour picker shows {string} next to colour {int}',
  async ({ world }, name: string, colour: number) => {
    await expect(menu(world).getByTestId(`colour-${colour}`)).toContainText(name);
  },
);

// --- US-2.11: layout changes and re-anchoring ---

const settingsStep =
  (apply: Record<string, unknown>) =>
  async ({ world }: { world: World }) => {
    await reader(world, () => undefined);
    await world.page.evaluate(
      (s) =>
        (
          window as unknown as { __leggio: { reader: { applySettings(x: unknown): unknown } } }
        ).__leggio.reader.applySettings(s),
      apply,
    );
  };

When('I change the font size to {int}%', async ({ world }, percent: number) =>
  settingsStep({ fontSizePercent: percent })({ world }),
);
When('I change the font to {string}', async ({ world }, font: string) =>
  settingsStep({ fontFamily: font.toLowerCase() })({ world }),
);
When('I change from page mode to continuous scroll', async ({ world }) =>
  settingsStep({ scrollMode: 'continuous' })({ world }),
);
When('I change the screen width from phone to PC', async ({ world }) => {
  await world.page.setViewportSize({ width: 390, height: 844 });
  await world.page.waitForTimeout(500);
  await world.page.setViewportSize({ width: 1280, height: 800 });
  await world.page.waitForTimeout(500);
});

Given(
  'a highlight whose CFI points a few words away from its quote {string}',
  async ({ world }, quote: string) => {
    rememberQuote(world, quote);
    await seedAnnotation(world, {
      bookId: 'dracula',
      kind: 'highlight',
      color: 2,
      locator: rangeLocator(quote, { from: 40 }),
      quote,
      note: null,
    });
  },
);

When('I open the page', async ({ world }) => {
  await openBook(world, 'Dracula');
  await ensureQuoteVisible(world, lastQuote(world));
});
