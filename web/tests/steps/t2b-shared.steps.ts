/**
 * Opening steps whose phrases other T2 stories also use. If test agent A defines the same phrase, the
 * coordinator keeps one definition (delete the duplicate here).
 */
import { expect } from '@playwright/test';
import { fixtureByTitle } from '../support/fixtures';
import { Given } from '../support/world';

Given('I am reading the PDF {string}', async ({ world }, title: string) => {
  const book = fixtureByTitle(title);
  await world.open(book);
  await world.waitUntilShown();
  await expect(world.page.getByTestId('progress-text')).toHaveText(`Page 1 of ${book.pages}`);
});
