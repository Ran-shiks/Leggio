import { expect } from '@playwright/test';
import { DEFAULT_SETTINGS } from '../../reader/src/host/Host';
import { fixtureByTitle } from '../support/fixtures';
import {
  BASE_FONT_PX,
  closeSettings,
  EMMA,
  lastSavedSettings,
  norm,
  openSettings,
  paragraphStyle,
  pdfCanvasWidth,
  pdfWhiteMargins,
  seedSettings,
  setNumber,
  t2b,
  THEME_COLORS,
  type ThemeName,
} from '../support/t2b-support';
import { Given, Then, When, type World } from '../support/world';

const THEME_OF_COLOUR: Record<string, ThemeName> = {
  white: 'light',
  black: 'dark',
  sepia: 'sepia',
};
const TEXT_COLOUR: Record<string, ThemeName> = {
  'dark grey': 'light',
  'light grey': 'dark',
  'dark brown': 'sepia',
};

type Extra = { textBounds(): { left: number; right: number; viewWidth: number } };

async function textBounds(world: World) {
  return world.reader((r) => (r as unknown as Extra).textBounds());
}

async function marginRatio(world: World): Promise<number> {
  const b = await textBounds(world);
  return Math.min(b.left, b.right) / b.viewWidth;
}

async function chooseTheme(world: World, theme: string): Promise<void> {
  await openSettings(world.page);
  await world.page.getByTestId(`settings-theme-${theme.toLowerCase()}`).click();
}

async function readingAnchor(world: World): Promise<string> {
  await world.reader((r) => r.goToFraction(0.3));
  await expect.poll(async () => norm(await world.reader((r) => r.visibleText())).length).toBeGreaterThan(40);
  return norm(await world.reader((r) => r.visibleText())).slice(0, 30);
}

Given('I am reading the EPUB {string} in page mode', async ({ world }, title: string) => {
  await world.open(fixtureByTitle(title));
  await world.waitUntilShown();
  await expect(world.page.getByTestId('reader-view')).toHaveAttribute('data-scroll-mode', 'pages');
});

Given('I chose the theme {string} and size {int}%', async ({ world }, theme: string, size: number) => {
  await world.open(fixtureByTitle('Dracula'));
  await world.waitUntilShown();
  await chooseTheme(world, theme);
  await setNumber(world.page, 'settings-font-size', size);
  await closeSettings(world.page);
  await expect
    .poll(() => lastSavedSettings(world.page).catch(() => null))
    .toMatchObject({
      theme: theme.toLowerCase(),
      fontSizePercent: size,
    });
});

When('I open another book', async ({ world }) => {
  const settings = await lastSavedSettings(world.page);
  const context = world.page.context();
  await world.page.close();
  const fresh = await context.newPage();
  world.page = fresh;
  await seedSettings(fresh, settings);
  await world.open(EMMA);
  await world.waitUntilShown();
});

When('I choose the theme {string}', async ({ world }, theme: string) => {
  // Light is the default: go through another theme first so the change is observable.
  if (theme === 'Light') await chooseTheme(world, 'Dark');
  await chooseTheme(world, theme);
  await closeSettings(world.page);
});

Then('the page background is {word} and the text is {}', async ({ world }, bg: string, text: string) => {
  const theme = THEME_OF_COLOUR[bg];
  expect(TEXT_COLOUR[text]).toBe(theme);
  const colours = THEME_COLORS[theme];
  await expect(world.page.getByTestId('reader-view')).toHaveCSS('background-color', colours.background);
  await expect.poll(async () => (await paragraphStyle(world.page))?.color).toBe(colours.text);
  const body = (await paragraphStyle(world.page))!.bodyBackground;
  expect(['rgba(0, 0, 0, 0)', 'transparent', colours.background]).toContain(body);
  expect((await lastSavedSettings(world.page)).theme).toBe(theme);
});

When(
  'I choose the font {string}, size {int}%, line spacing {float} and wide margins',
  async ({ world }, font: string, size: number, spacing: number) => {
    const state = t2b(world);
    state.anchor = await readingAnchor(world);
    // Start from a different font so every change below is observable.
    await openSettings(world.page);
    await world.page.getByTestId('settings-font-sans').click();
    await expect.poll(async () => (await paragraphStyle(world.page))?.fontFamily).toMatch(/sans-serif/);
    state.marginBaseline = await marginRatio(world);
    await world.page.getByTestId(`settings-font-${font.toLowerCase()}`).click();
    await setNumber(world.page, 'settings-font-size', size);
    await setNumber(world.page, 'settings-line-spacing', spacing);
    await world.page.getByTestId('settings-margins-wide').click();
    await closeSettings(world.page);
  },
);

Then('the text uses those settings', async ({ world }) => {
  await expect
    .poll(async () => (await paragraphStyle(world.page))?.fontFamily ?? '')
    .toMatch(/^(?!.*sans-serif).*\bserif\b/);
  await expect
    .poll(async () => (await paragraphStyle(world.page))?.fontSizePx ?? 0)
    .toBeCloseTo((BASE_FONT_PX * 120) / 100, 0);
  await expect
    .poll(async () => {
      const s = await paragraphStyle(world.page);
      return s ? s.lineHeightPx / s.fontSizePx : 0;
    })
    .toBeCloseTo(1.6, 1);
  const ratio = await marginRatio(world);
  expect(ratio).toBeGreaterThanOrEqual(0.12);
  expect(ratio).toBeGreaterThan(t2b(world).marginBaseline * 1.5);
  expect(await lastSavedSettings(world.page)).toMatchObject({
    fontFamily: 'serif',
    fontSizePercent: 120,
    lineSpacing: 1.6,
    margins: 'wide',
  });
});

Then('the reading position stays on the same passage', async ({ world }) => {
  const { anchor } = t2b(world);
  expect(anchor.length).toBeGreaterThan(20);
  await expect.poll(async () => norm(await world.reader((r) => r.visibleText()))).toContain(anchor);
});

When('I choose continuous scrolling', async ({ world }) => {
  t2b(world).anchor = await readingAnchor(world);
  await openSettings(world.page);
  await world.page.getByTestId('settings-mode-continuous').click();
  await closeSettings(world.page);
});

Then('the book scrolls vertically', async ({ world }) => {
  const view = world.page.getByTestId('reader-view');
  await expect(view).toHaveAttribute('data-scroll-mode', 'continuous');
  const before = norm(await world.reader((r) => r.visibleText()));
  const box = (await view.boundingBox())!;
  await world.page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await world.page.mouse.wheel(0, 600);
  await expect.poll(async () => norm(await world.reader((r) => r.visibleText()))).not.toBe(before);
  await world.page.mouse.wheel(0, -600); // back to the passage
  await expect.poll(async () => norm(await world.reader((r) => r.visibleText()))).toBe(before);
  expect((await lastSavedSettings(world.page)).scrollMode).toBe('continuous');
});

When('I set the zoom to {int}%', async ({ world }, percent: number) => {
  t2b(world).zoomBaselineWidth = await pdfCanvasWidth(world.page);
  await openSettings(world.page);
  await setNumber(world.page, 'settings-zoom', percent);
  await closeSettings(world.page);
});

Then('the page is shown at {int}%', async ({ world }, percent: number) => {
  await expect(world.page.getByTestId('reader-view')).toHaveAttribute('data-zoom', String(percent));
  const base = t2b(world).zoomBaselineWidth;
  expect(base).toBeGreaterThan(100);
  await expect.poll(() => pdfCanvasWidth(world.page)).toBeCloseTo((base * percent) / 100, -1);
  expect((await lastSavedSettings(world.page)).pdfZoomPercent).toBe(percent);
});

When('I turn on {string}', async ({ world }, label: string) => {
  t2b(world).cropBaseline = await pdfWhiteMargins(world.page);
  await openSettings(world.page);
  await world.page.getByRole('checkbox', { name: label }).check();
  await closeSettings(world.page);
});

Then('the white margins around the text are hidden', async ({ world }) => {
  const before = t2b(world).cropBaseline!;
  expect(Math.max(before.left, before.right, before.top, before.bottom)).toBeGreaterThan(0.15);
  await expect(world.page.getByTestId('reader-view')).toHaveAttribute('data-crop', 'true');
  await expect(world.page.getByTestId('pdf-page-canvas')).toHaveAttribute('data-rendered', 'true');
  await expect
    .poll(async () => {
      const m = await pdfWhiteMargins(world.page);
      return Math.max(m.left, m.right, m.top, m.bottom);
    })
    .toBeLessThan(0.08);
  expect((await lastSavedSettings(world.page)).pdfCropMargins).toBe(true);
});

Then('the theme is {string} and the size is {int}%', async ({ world }, theme: string, size: number) => {
  const colours = THEME_COLORS[theme.toLowerCase() as ThemeName];
  await expect(world.page.getByTestId('reader-view')).toHaveCSS('background-color', colours.background);
  await expect.poll(async () => (await paragraphStyle(world.page))?.color).toBe(colours.text);
  await expect
    .poll(async () => (await paragraphStyle(world.page))?.fontSizePx ?? 0)
    .toBeCloseTo((BASE_FONT_PX * size) / 100, 0);
  await openSettings(world.page);
  await expect(world.page.getByTestId('settings-font-size')).toHaveValue(String(size));
  expect(DEFAULT_SETTINGS.theme).toBe('light'); // the values above are not the defaults
});
