/** US-3.16: measuring the reading column and choosing the reading width (hooks in the design notes). */
import { expect, type Page } from '@playwright/test';
import { openSettings } from './t2b-support';

export const READING_WIDTH_KEY = 'leggio.readingWidth';
export const TOLERANCE_POINTS = 6;
export const MIN_COLUMN_PX = 480;

export async function boxOf(
  page: Page,
  id: string,
): Promise<{ x: number; y: number; width: number; height: number }> {
  const target = page.getByTestId(id).first();
  await expect(target, `test id "${id}" is shown`).toBeVisible();
  const b = await target.boundingBox();
  if (!b) throw new Error(`"${id}" has no box`);
  return b;
}

export const columnWidth = async (page: Page): Promise<number> => (await boxOf(page, 'reading-column')).width;

/** Opens the Aa panel and picks one of the Narrow / Medium / Wide / Full radios of `reading-width`. */
export async function chooseReadingWidth(page: Page, name: string): Promise<void> {
  await openSettings(page);
  const group = page.getByTestId('reading-width');
  await expect(group, 'the Aa panel has a reading width setting').toBeVisible();
  await group.getByRole('radio', { name, exact: true }).click();
}

/** PDF only: the two buttons "Fit width" and "Fit page" of the Aa panel. */
export async function chooseFit(page: Page, name: 'Fit width' | 'Fit page'): Promise<void> {
  await openSettings(page);
  const id = name === 'Fit width' ? 'fit-width' : 'fit-page';
  const button = page.getByTestId(id);
  await expect(button, `the Aa panel has "${name}" for a PDF`).toBeVisible();
  await expect(button).toHaveAccessibleName(name);
  await button.click();
}
