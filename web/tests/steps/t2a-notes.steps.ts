import { expect } from '@playwright/test';
import {
  countInFrames,
  ensureNote,
  highlightFor,
  lastQuote,
  menu,
  openNoteEditor,
  rememberQuote,
  selectQuote,
  tapHighlight,
  writeNote,
} from '../support/t2-annotations';
import { Given, Then } from '../support/world';
import { When } from '../support/t2-when';

When('I tap the highlight and write the note {string}', async ({ world }, note: string) => {
  await tapHighlight(world, lastQuote(world));
  await menu(world).getByRole('button', { name: 'Add note', exact: true }).click();
  await writeNote(world, note);
});

When('I select the text {string} and choose {string}', async ({ world }, quote: string, action: string) => {
  await selectQuote(world, quote);
  await menu(world).getByRole('button', { name: action, exact: true }).click();
});

When('I write the note {string}', async ({ world }, note: string) => writeNote(world, note));

Given('the highlight {string} has the note {string}', async ({ world }, quote: string, note: string) =>
  ensureNote(world, quote, note),
);

When('I tap the note icon in the margin', async ({ world }) => {
  const annotation = await highlightFor(world, lastQuote(world));
  await world.page.getByTestId(`note-icon-${annotation.id}`).click();
});

When('I change the note to {string}', async ({ world }, note: string) => {
  await openNoteEditor(world, lastQuote(world));
  await writeNote(world, note);
});

When('I delete the note', async ({ world }) => {
  await openNoteEditor(world, lastQuote(world));
  await world.page.getByTestId('note-delete').click();
});

Then('a note icon is shown in the margin next to the highlight', async ({ world }) => {
  const annotation = await highlightFor(world, lastQuote(world));
  await expect(world.page.getByTestId(`note-icon-${annotation.id}`)).toBeVisible();
});

Then('the highlight has the note {string}', async ({ world }, note: string) => {
  await expect.poll(async () => (await highlightFor(world, lastQuote(world))).note).toBe(note);
});

Then('I see the note {string}', async ({ world }, note: string) => {
  await expect(world.page.getByTestId('note-text')).toHaveText(note);
});

Then('no note icon is shown next to it', async ({ world }) => {
  const quote = lastQuote(world);
  await expect.poll(async () => (await highlightFor(world, quote)).note || null).toBeNull();
  await expect(world.page.locator('[data-testid^="note-icon-"]')).toHaveCount(0);
  expect(await countInFrames(world, '[data-testid^="note-icon-"]')).toBe(0);
  rememberQuote(world, quote);
});
