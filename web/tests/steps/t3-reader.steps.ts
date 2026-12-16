/** US-3.07 (reading on the PC) and US-3.08 (changes on every device), browser side. */
import { expect } from '@playwright/test';
import {
  expectHighlighted,
  highlightQuote,
  inFrames,
  menu,
  expectMarginNotesSelected,
  normalise,
  openPanel,
  reader,
  rememberQuote,
  showList,
} from '../support/t2-annotations';
import { chooseFit } from '../support/t3-reading-area';
import { rangeLocator } from '../support/t2-seed';
import { demo, highlightOnPhone } from '../support/t3-demo';
import {
  chooseBookAction,
  expectBottomBar,
  openLibrary,
  phonePosition,
  positionOfSentence,
  readerPercent,
  t3,
  waitFor,
} from '../support/t3-browser';
import { Given, Then, type World } from '../support/world';
import { hasActed, When } from '../support/t2-when';

const progressText = async (world: World) => (await world.progressText()).trim();
const shownText = async (world: World) => normalise(await reader(world, (r) => r.visibleText()));

// --- US-3.07 ---

Given(
  'I read {string} on the phone up to the sentence {string}',
  async ({ world }, title: string, sentence: string) => {
    const book = await demo.book(title);
    const place = positionOfSentence(sentence);
    await demo.readUpTo(book.id, place, place.progression);
    t3(world).bookId = book.id;
  },
);

Then('the sentence {string} is on the page shown', async ({ world }, sentence: string) => {
  await expect.poll(() => shownText(world)).toContain(sentence);
});

Given(
  'I highlighted {string} with colour {int} on the phone',
  async ({ world }, quote: string, colour: number) => {
    const book = await demo.book('Dracula');
    const a = highlightOnPhone(book.id, rangeLocator(quote), quote, colour);
    await demo.saveAnnotation(a);
    const s = t3(world);
    s.annotationId = a.id;
    s.quote = quote;
  },
);

/** As a Given it makes the highlight with the mouse in the browser; after a When it checks what is drawn. */
Then(
  'the text {string} is highlighted with colour {int}',
  async ({ world }, quote: string, colour: number) => {
    rememberQuote(world, quote);
    const s = t3(world);
    s.quote = quote;
    s.colour = colour;
    if (!hasActed(world)) await highlightQuote(world, quote, colour);
    else await expectHighlighted(world, quote, colour);
    const drawn = await reader(world, (r) => r.highlights());
    s.annotationId = drawn.find((h) => normalise(h.text) === quote)?.id ?? s.annotationId;
  },
);

Given('the browser window is at least {int} pixels wide', async ({ world }, width: number) => {
  await world.page.setViewportSize({ width: width + 100, height: 800 });
});

Then('the annotations panel is shown next to the text', async ({ world }) => {
  const layout = world.page.getByTestId('reader-layout');
  await expect(layout).toHaveAttribute('data-layout', 'wide');
  // A fresh browser opens in "Margin notes" (UI.md); the docked list is the "List" view, chosen with the toggle.
  await expectMarginNotesSelected(world.page);
  await showList(world.page);
  await expectBottomBar(world.page);
  const panel = world.page.getByTestId('annotations-panel');
  await expect(panel).toBeVisible(); // without pressing "annotations-button"
  await expect(panel).toHaveAttribute('data-docked', 'true');
  const view = (await world.page.getByTestId('reader-view').boundingBox())!;
  const side = (await panel.boundingBox())!;
  const apart = side.x >= view.x + view.width - 1 || side.x + side.width <= view.x + 1;
  expect(apart, 'the panel overlaps the text').toBe(true);
});

Then('the reader shows {string} selected in the view toggle', async ({ world }, view: string) => {
  expect(view).toBe('Margin notes');
  await expectMarginNotesSelected(world.page);
});

When('I click {string} on {string}', async ({ world }, button: string, title: string) => {
  expect(button).toBe('Download');
  const book = await demo.book(title);
  await openLibrary(world);
  const saved = world.page.waitForEvent('download');
  saved.catch(() => undefined);
  t3(world).download = saved;
  await chooseBookAction(world.page, book.id, 'Download');
});

Then('the browser saves the file {string}', async ({ world }, name: string) => {
  const download = await t3(world).download!;
  expect(download.suggestedFilename()).toBe(name);
  expect(await download.failure()).toBeNull();
});

// --- US-3.08 ---

When(
  'I highlight {string} with colour {int} in the browser',
  async ({ world }, quote: string, colour: number) => {
    await highlightQuote(world, quote, colour);
    const s = t3(world);
    s.quote = quote;
    s.colour = colour;
  },
);

Then('the phone shows that highlight within {int} seconds', async ({ world }, seconds: number) => {
  const s = t3(world);
  await expect
    .poll(
      async () =>
        (await demo.annotations(s.bookId!)).some(
          (a) =>
            a.kind === 'highlight' &&
            a.deletedAt === null &&
            normalise(a.quote ?? '') === s.quote &&
            a.color === s.colour,
        ),
      waitFor(seconds),
    )
    .toBe(true);
});

Given('the highlight {string} has the note {string}', async ({ world }, quote: string, note: string) => {
  const s = t3(world);
  const a = highlightOnPhone(s.bookId!, rangeLocator(quote), quote, 1, note);
  await demo.saveAnnotation(a);
  s.annotationId = a.id;
  s.quote = quote;
  rememberQuote(world, quote);
  await expectHighlighted(world, quote); // the open browser has already learnt about it
});

When('I change the note on the phone to {string}', async ({ world }, note: string) => {
  const s = t3(world);
  const current = (await demo.annotations(s.bookId!)).find((a) => a.id === s.annotationId)!;
  await demo.saveAnnotation({ ...current, note, updatedAt: Date.now() + 1000 });
});

Then(
  'the browser shows the note {string} within {int} seconds',
  async ({ world }, note: string, seconds: number) => {
    await openPanel(world);
    const entry = world.page.locator(
      `[data-testid="annotation-entry"][data-annotation-id="${t3(world).annotationId}"]`,
    );
    await expect(entry.getByTestId('entry-note')).toHaveText(note, waitFor(seconds));
  },
);

When('I delete the highlight in the browser', async ({ world }) => {
  const s = t3(world);
  const pieces = await inFrames(world, `[data-testid="highlight-${s.annotationId}"]`);
  await pieces.first().click();
  await expect(menu(world)).toBeVisible();
  await menu(world).getByRole('button', { name: 'Delete', exact: true }).click();
});

Then('the phone no longer shows it within {int} seconds', async ({ world }, seconds: number) => {
  const s = t3(world);
  await expect
    .poll(
      async () =>
        (await demo.annotations(s.bookId!)).some((a) => a.id === s.annotationId && a.deletedAt === null),
      waitFor(seconds),
    )
    .toBe(false);
});

/** As a Given it moves the browser there; after a When it checks the percentage shown. */
Then('the browser shows {string} at {int}%', async ({ world }, _title: string, percent: number) => {
  const near = async () => Math.abs(readerPercent(await progressText(world)) - percent);
  if (!hasActed(world)) {
    await world.waitUntilShown();
    await reader(world, (r, f: number) => r.goToFraction(f), percent / 100);
    const s = t3(world);
    await expect.poll(near).toBeLessThanOrEqual(3);
    s.progressBefore = readerPercent(await progressText(world));
    s.textBefore = await shownText(world);
  } else {
    await expect.poll(near).toBeLessThanOrEqual(3);
  }
});

When(
  'I read on the phone up to {int}%, in chapter {int}',
  async ({ world }, percent: number, chapter: number) => {
    const s = t3(world);
    await demo.readUpTo(s.bookId!, phonePosition(percent, chapter), percent / 100);
  },
);

Then('the browser stays at {int}%', async ({ world }, percent: number) => {
  const s = t3(world);
  // The event has surely arrived once the offer is shown; only then does "stays" mean something.
  await expect(world.page.getByTestId('reader-offer')).toBeVisible();
  expect(Math.abs(readerPercent(await progressText(world)) - percent)).toBeLessThanOrEqual(3);
  expect(await shownText(world)).toBe(s.textBefore);
});

Then('the browser shows {string}', async ({ world }, text: string) => {
  const id = text.startsWith('You reached') ? 'reader-offer' : 'server-stopped';
  const target = world.page.getByTestId(id);
  await expect(target).toBeVisible();
  expect(normalise(await target.innerText())).toContain(text);
});

When('I choose {string}', async ({ world }, what: string) => {
  const ids: Record<string, string> = {
    'Go there': 'offer-go',
    'Stay here': 'offer-stay',
    Delete: 'delete-confirm',
  };
  if (what === 'Fit width' || what === 'Fit page') return chooseFit(world.page, what); // US-3.16
  await world.page.getByTestId(ids[what]).click();
});

Given('the browser shows the offer to go to {int}%', async ({ world }, percent: number) => {
  const s = t3(world);
  await reader(world, (r, f: number) => r.goToFraction(f), 0.3);
  await expect.poll(async () => readerPercent(await progressText(world))).toBeGreaterThanOrEqual(27);
  s.progressBefore = readerPercent(await progressText(world));
  s.textBefore = await shownText(world);
  await demo.readUpTo(s.bookId!, phonePosition(percent, 7), percent / 100);
  await expect(world.page.getByTestId('reader-offer')).toBeVisible();
});

Then('the offer disappears and the browser stays where it is', async ({ world }) => {
  const s = t3(world);
  await expect(world.page.getByTestId('reader-offer')).toHaveCount(0);
  expect(readerPercent(await progressText(world))).toBe(s.progressBefore);
  expect(await shownText(world)).toBe(s.textBefore);
});
