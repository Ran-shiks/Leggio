/** US-5.06 (web): the pages follow the browser's language. Expected texts come from the Gherkin only. */
import { expect } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { DEMO_ORIGIN } from '../support/t3-ports';
import { t5 } from '../support/t5-support';
import { Given, Then, When } from '../support/world';

const LOCALES: Record<string, string> = { Italian: 'it-IT', English: 'en-US' };

Given('the browser language is {word}', async ({ world }, language: string) => {
  const locale = LOCALES[language];
  if (!locale) throw new Error(`no locale known for "${language}"`);
  await demo.reset();
  const browser = world.page.context().browser()!;
  const context = await browser.newContext({ baseURL: DEMO_ORIGIN, locale });
  t5(world).contexts.push(context);
  world.page = await context.newPage();
});

When('I open the entry page', async ({ world }) => {
  await world.page.goto('/');
  await expect(world.page).toHaveURL(/#\/enter/);
});

Then('the code field is labelled {string}', async ({ world }, label: string) => {
  await expect(world.page.getByLabel(label, { exact: true })).toBeVisible();
});
