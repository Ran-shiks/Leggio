/** US-3.09: keyboard shortcuts in the reader on the PC. */
import { expect } from '@playwright/test';
import { menu, normalise, reader, selectQuote } from '../support/t2-annotations';
import { demo } from '../support/t3-demo';
import { t3 } from '../support/t3-browser';
import { Given, Then, type World } from '../support/world';
import { When } from '../support/t2-when';

const shownText = async (world: World) => normalise(await reader(world, (r) => r.visibleText()));
const position = async (world: World) => (await reader(world, (r) => r.currentLocator()))?.progression ?? 0;

interface Marks {
  __findPrevented?: boolean | null;
}

/** A real mouse selection inside the book leaves the keyboard focus in the book's frame; do the same. */
async function focusFrameWithSelection(world: World): Promise<void> {
  for (const frame of world.page.frames()) {
    if (frame === world.page.mainFrame()) continue;
    await frame
      .evaluate(() => {
        if ((document.getSelection()?.toString() ?? '') !== '') window.focus();
      })
      .catch(() => undefined);
  }
}

async function watchFind(world: World): Promise<void> {
  for (const frame of world.page.frames())
    await frame
      .evaluate(() => {
        const w = window as unknown as Marks;
        w.__findPrevented = null;
        window.addEventListener('keydown', (e) => {
          if (e.ctrlKey && e.key.toLowerCase() === 'f') w.__findPrevented = e.defaultPrevented;
        });
      })
      .catch(() => undefined);
}

async function press(world: World, keys: string): Promise<void> {
  const s = t3(world);
  if (keys === 'ArrowLeft') {
    // "previous page" needs a page before this one.
    await reader(world, (r, f: number) => r.goToFraction(f), 0.3);
    await expect.poll(() => position(world)).toBeGreaterThan(0.2);
  }
  s.textBefore = await shownText(world);
  s.progressBefore = await position(world);
  await focusFrameWithSelection(world);
  if (keys === 'Control+F') await watchFind(world);
  await world.page.keyboard.press(keys);
}

When('I select the text {string}', async ({ world }, quote: string) => selectQuote(world, quote));

When('I press the key {string}', async ({ world }, key: string) => press(world, key));

When('I press {string}', async ({ world }, keys: string) => press(world, keys));

Then('the reader shows the next page', async ({ world }) => {
  const s = t3(world);
  await expect.poll(() => shownText(world)).not.toBe(s.textBefore);
  expect(await position(world)).toBeGreaterThan(s.progressBefore!);
});

Then('the reader shows the previous page', async ({ world }) => {
  const s = t3(world);
  await expect.poll(() => shownText(world)).not.toBe(s.textBefore);
  expect(await position(world)).toBeLessThan(s.progressBefore!);
});

Then('the current page is bookmarked', async ({ world }) => {
  await expect(world.page.getByTestId('bookmark-button')).toHaveAttribute('aria-pressed', 'true');
  const bookId = t3(world).bookId!;
  await expect
    .poll(async () =>
      (await demo.annotations(bookId)).some((a) => a.kind === 'bookmark' && a.deletedAt === null),
    )
    .toBe(true);
});

Then('the search in the book opens', async ({ world }) => {
  await expect(world.page.getByTestId('search-panel')).toBeVisible();
  // The browser's own find bar must not open: the reader prevented the default of Ctrl+F.
  for (const frame of world.page.frames()) {
    const seen = await frame.evaluate(() => (window as unknown as Marks).__findPrevented).catch(() => null);
    expect(seen, 'Ctrl+F reached the page without preventDefault').not.toBe(false);
  }
});

Then('a note editor opens for {string}', async ({ world }, quote: string) => {
  const input = world.page.getByTestId('note-input');
  await expect(input).toBeVisible();
  await expect(input).toBeFocused();
  await expect
    .poll(async () => (await reader(world, (r) => r.highlights())).some((h) => normalise(h.text) === quote))
    .toBe(true);
});

const colours = async (world: World) =>
  JSON.stringify((await reader(world, (r) => r.highlights())).map((h) => [h.id, h.colour]).sort());

Given('the note editor is open', async ({ world }) => {
  await selectQuote(world, 'I am the last of my race');
  await menu(world).getByRole('button', { name: 'Add note', exact: true }).click();
  await expect(world.page.getByTestId('note-input')).toBeVisible();
  t3(world).coloursBefore = await colours(world);
});

When('I type {string}', async ({ world }, text: string) => {
  await world.page.getByTestId('note-input').click();
  await world.page.keyboard.type(text);
});

Then('the note contains {string}', async ({ world }, text: string) => {
  await expect.poll(() => world.page.getByTestId('note-input').inputValue()).toContain(text);
});

Then('no highlight colour has changed', async ({ world }) => {
  expect(await colours(world)).toBe(t3(world).coloursBefore);
});
