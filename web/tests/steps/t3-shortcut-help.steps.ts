/** US-3.15: the list of keyboard shortcuts. "I press {string}" is the US-3.09 step. */
import { expect } from '@playwright/test';
import { createBdd } from 'playwright-bdd';
import { demo } from '../support/t3-demo';
import { t3 } from '../support/t3-browser';
import { test, Then, type World } from '../support/world';

/** The story has no "the server is running" background: start from a clean demo server and its code. */
const { Before } = createBdd(test);
Before({ tags: '@US-3.15' }, async ({ world }) => {
  const state = await demo.reset();
  t3(world).code = state.code;
});

/** SEAM (UI-tests-notes.md): a dialog named "Keyboard shortcuts" with one <kbd> per key. */
const dialog = (world: World) => world.page.getByRole('dialog', { name: 'Keyboard shortcuts' });

Then('I see the list of keyboard shortcuts', async ({ world }) => {
  await expect(dialog(world)).toBeVisible();
  expect(await dialog(world).locator('kbd').count()).toBeGreaterThanOrEqual(6);
});

Then('the list closes', async ({ world }) => {
  await expect(dialog(world)).toBeHidden();
});
