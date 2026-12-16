import { expect, type Page } from '@playwright/test';
import { Given, Then, When } from '../support/world';

async function openSearch(page: Page): Promise<void> {
  if (!(await page.getByTestId('search-panel').isVisible())) await page.getByTestId('search-button').click();
  await expect(page.getByTestId('search-panel')).toBeVisible();
}

async function searchFor(page: Page, term: string): Promise<void> {
  await openSearch(page);
  const input = page.getByTestId('search-input');
  await input.fill(term);
  await input.press('Enter');
  await expect(page.getByTestId('search-panel')).toHaveAttribute('data-state', 'done');
}

When('I search the book for {string}', async ({ world }, term: string) => searchFor(world.page, term));

Given('I searched the book for {string}', async ({ world }, term: string) => searchFor(world.page, term));

When('I open the search', async ({ world }) => openSearch(world.page));

When('I tap the first result', async ({ world }) => {
  await world.page.getByTestId('search-result').first().click();
});

Then('I see {int} result with the surrounding words and its chapter', async ({ world }, count: number) => {
  const results = world.page.getByTestId('search-result');
  await expect(results).toHaveCount(count);
  await expect(results.first().getByTestId('search-result-context')).toContainText(
    /castle is a veritable prison/i,
  );
  await expect(results.first().getByTestId('search-result-location')).toHaveText('Chapter 3');
});

Then('I see at least {int} result', async ({ world }, count: number) => {
  const results = world.page.getByTestId('search-result');
  await expect.poll(() => results.count()).toBeGreaterThanOrEqual(count);
  await expect(results.first().getByTestId('search-result-context').locator('mark')).toHaveText(/veritable/i);
});

Then('the text {string} is on the page shown and marked', async ({ world }, text: string) => {
  await expect
    .poll(async () => (await world.reader((r) => r.visibleText())).replace(/\s+/g, ' '))
    .toContain(text);
  await expect
    .poll(async () =>
      (await world.reader((r) => (r as unknown as { markedText(): string[] }).markedText())).map((t) =>
        t.toLowerCase(),
      ),
    )
    .toContain(text.toLowerCase());
});

Then('each result shows its page number', async ({ world }) => {
  const results = world.page.getByTestId('search-result');
  // "feedback loop" is on pages 30, 31 and 150 of the fixture.
  await expect(results).toHaveCount(3);
  await expect(results.getByTestId('search-result-location')).toHaveText(['Page 30', 'Page 31', 'Page 150']);
});
