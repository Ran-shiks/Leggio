/** US-4.03 and US-4.06 (web): what a guest reads and sees, and the admin's "Show notes of" overlay. */
import { expect } from '@playwright/test';
import { countInFrames, inFrames, menu, normalise, openPanel, reader } from '../support/t2-annotations';
import { demo, highlightOnPhone } from '../support/t3-demo';
import { phonePosition } from '../support/t3-browser';
import {
  adminBrowser,
  EMMA_FILE,
  guestBrowser,
  guestOf,
  openBookOn,
  t4,
  ready,
  waitFor,
} from '../support/t4-browser';
import { guests, placeOf, rangeAt, wordsAt } from '../support/t4-demo';
import { Given, Then, When, type World } from '../support/world';

const MARCO_HIGHLIGHT = 'marco-highlight-1';
const MARCO_LIVE_HIGHLIGHT = 'marco-highlight-2';

/** Turns pages until the quote is on the page shown (the quote's place is computed from the generated EPUB). */
async function goToQuote(world: World, quote: string): Promise<void> {
  const shown = async () => normalise(await reader(world, (r) => r.visibleText())).includes(quote);
  const hint = placeOf(EMMA_FILE, quote).progression;
  for (let d = 0; d <= 0.12; d += 0.004) {
    for (const f of d === 0 ? [hint] : [hint + d, hint - d]) {
      if (f < 0 || f > 1) continue;
      await reader(world, (r, x: number) => r.goToFraction(x), f);
      if (await shown()) return;
    }
  }
  throw new Error(`the quote "${quote}" was not found on any page of "Emma"`);
}

const nameOfToggle = (label: string): string => {
  const m = label.match(/^Show notes of (.+)$/);
  if (!m) throw new Error(`not a "Show notes of ..." label: ${label}`);
  return m[1];
};

// --- US-4.03 ---

Given(
  'the admin is reading {string} at {int}% with a highlight on {string}',
  async ({ world }, title: string, percent: number, quote: string) => {
    await ready(world);
    const book = await demo.book(title);
    const s = t4(world);
    const a = highlightOnPhone(book.id, rangeAt(EMMA_FILE, quote).locator, quote, 1);
    await demo.saveAnnotation(a);
    await demo.readUpTo(book.id, phonePosition(percent, 2), percent / 100);
    s.annotationId = a.id;
    s.quote = quote;
  },
);

When('{string} opens {string}', async ({ world }, name: string, title: string) => {
  const page = await guestBrowser(world, name);
  await openBookOn(world, page, 'guest', await demo.book(title));
});

Then('{string} opens at the beginning for him', async ({ world }, title: string) => {
  expect(world.book?.id, `the reader shows ${title}`).toBeTruthy();
  await expect(world.page.getByTestId('reader-layout')).toHaveAttribute('data-role', 'guest');
  await expect(world.page.getByTestId('progress-text')).toHaveText(/^\s*0\s*%/);
  await expect(world.page.getByTestId('annotations-button')).toBeVisible();
});

When(
  '{string} opens {string} at the page with {string}',
  async ({ world }, name: string, title: string, quote: string) => {
    const page = await guestBrowser(world, name);
    await openBookOn(world, page, 'guest', await demo.book(title));
    await goToQuote(world, quote);
  },
);

Then('the text {string} is not highlighted for him', async ({ world }, quote: string) => {
  // The admin's highlight exists on the phone, so "nothing drawn" is a statement about this guest.
  expect(
    (await demo.annotations(t4(world).bookId!)).some((a) => a.quote === quote),
    'the admin highlight',
  ).toBe(true);
  expect(normalise(await reader(world, (r) => r.visibleText()))).toContain(quote);
  await world.page.waitForTimeout(1000);
  expect(await reader(world, (r) => r.highlights())).toEqual([]);
  expect(await countInFrames(world, '[data-testid^="highlight-"]')).toBe(0);
  await openPanel(world);
  await expect(world.page.getByTestId('annotations-panel').getByTestId('annotation-entry')).toHaveCount(0);
});

// --- US-4.06 ---

Given(
  '{string} highlighted {string} with colour {int} and the note {string}',
  async ({ world }, name: string, quote: string, colour: number, note: string) => {
    const guest = guestOf(world, name);
    const book = await demo.book('Emma');
    const a = highlightOnPhone(
      book.id,
      rangeAt(EMMA_FILE, quote).locator,
      quote,
      colour,
      note,
      MARCO_HIGHLIGHT,
    );
    await guests.saveAnnotation(guest.profileId, a);
    const s = t4(world);
    s.quote = quote;
    s.annotationId = a.id;
  },
);

/** The admin opens Emma, shows the annotations panel and presses "Show notes of <guest>". */
async function turnOn(world: World, label: string): Promise<void> {
  const name = nameOfToggle(label);
  const page = await adminBrowser(world);
  await openBookOn(world, page, 'owner', await demo.book('Emma'));
  await openPanel(world);
  const toggle = page.getByTestId(`overlay-toggle-${guestOf(world, name).profileId}`);
  await expect(toggle).toHaveText(label);
  await expect(toggle).toHaveAttribute('aria-pressed', 'false');
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-pressed', 'true');
}

When('I open {string} as the admin and turn on {string}', async ({ world }, title: string, label: string) => {
  expect(title).toBe('Emma');
  await turnOn(world, label);
});

Then(
  "the text {string} shows {word}'s highlight with faded colours",
  async ({ world }, quote: string, name: string) => {
    const guest = guestOf(world, name);
    await goToQuote(world, quote);
    await expect
      .poll(async () => (await reader(world, (r) => r.highlights())).map((h) => normalise(h.text)))
      .toContain(quote);
    const pieces = await inFrames(world, `[data-testid="highlight-${t4(world).annotationId}"]`);
    const first = pieces.first();
    await expect(first).toHaveAttribute('data-overlay', 'true');
    await expect(first).toHaveAttribute('data-owner', guest.profileId);
    await expect(first).toHaveAttribute('data-faded', 'true');
    await expect(first).toHaveAttribute('data-colour', '2');
    const strength = await first.evaluate((el) => {
      const cs = getComputedStyle(el);
      const parts = cs.backgroundColor.match(/rgba?\(([^)]+)\)/)?.[1].split(',') ?? [];
      const alpha = parts.length === 4 ? parseFloat(parts[3]) : 1;
      return { opacity: parseFloat(cs.opacity), alpha, fill: parseFloat(cs.fillOpacity || '1') };
    });
    expect(
      strength.opacity < 1 || strength.alpha < 1 || strength.fill < 1,
      `the overlay highlight is drawn in full colour: ${JSON.stringify(strength)}`,
    ).toBe(true);
  },
);

Then(
  "the annotations panel lists {word}'s note {string} under his name",
  async ({ world }, name: string, note: string) => {
    const guest = guestOf(world, name);
    await openPanel(world);
    const panel = world.page.getByTestId('annotations-panel');
    await expect(panel.getByTestId(`annotations-group-${guest.profileId}`)).toContainText(name);
    const entry = panel.locator(`[data-testid="annotation-entry"][data-owner="${guest.profileId}"]`);
    await expect(entry).toHaveCount(1);
    await expect(entry).toHaveAttribute('data-readonly', 'true');
    await expect(entry.getByTestId('entry-owner')).toHaveText(name);
    await expect(entry.getByTestId('entry-note')).toHaveText(note);
  },
);

Given('{string} is on for {string}', async ({ world }, label: string, title: string) => {
  expect(title).toBe('Emma');
  await turnOn(world, label);
});

When("I tap {word}'s highlight", async ({ world }, name: string) => {
  expect(guestOf(world, name).name).toBe(name);
  const pieces = await inFrames(world, `[data-testid="highlight-${t4(world).annotationId}"]`);
  await pieces.first().click();
  await expect(menu(world)).toBeVisible();
});

Then('I can read the note but not change or delete it', async ({ world }) => {
  const s = t4(world);
  const shown = menu(world);
  await expect(shown).toHaveAttribute('data-mode', 'readonly');
  await expect(shown.getByTestId('readonly-note')).toHaveText('Irony');
  await expect(shown.getByTestId('readonly-owner')).toHaveText('Marco');
  for (const colour of [1, 2, 3, 4, 5]) await expect(shown.getByTestId(`colour-${colour}`)).toHaveCount(0);
  for (const name of ['Add note', 'Edit note', 'Delete'])
    await expect(shown.getByRole('button', { name, exact: true })).toHaveCount(0);
  // The note icon opens the same note without an edit button.
  await world.page.getByTestId(`note-icon-${s.annotationId}`).dispatchEvent('click');
  await expect(world.page.getByTestId('note-edit')).toHaveCount(0);
});

Given('{string} is on and {string} is open as the admin', async ({ world }, label: string, title: string) => {
  expect(title).toBe('Emma');
  await turnOn(world, label);
});

When('{string} adds a highlight', async ({ world }, name: string) => {
  const quote = wordsAt(EMMA_FILE, 1, 2, 4);
  const book = await demo.book('Emma');
  const a = highlightOnPhone(
    book.id,
    rangeAt(EMMA_FILE, quote).locator,
    quote,
    3,
    null,
    MARCO_LIVE_HIGHLIGHT,
  );
  await guests.saveAnnotation(guestOf(world, name).profileId, a);
  const s = t4(world);
  s.quote = quote;
  s.annotationId = a.id;
});

Then('the admin sees it within {int} seconds', async ({ world }, seconds: number) => {
  const s = t4(world);
  // No reload: the open reader must learn about it from annotation.changed.
  const entry = world.page.locator(
    `[data-testid="annotation-entry"][data-annotation-id="${s.annotationId}"]`,
  );
  await expect(entry).toBeVisible(waitFor(seconds));
  await expect(entry).toHaveAttribute('data-readonly', 'true');
  await goToQuote(world, s.quote!);
  await expect
    .poll(() => countInFrames(world, `[data-testid="highlight-${s.annotationId}"][data-overlay="true"]`))
    .toBeGreaterThan(0);
});
