/**
 * Phone bar colours (docs/design/PHONE-BAR-COLOURS.md). On the phone layout (touch, `.bar-phone`) the bottom bar follows
 * the READING theme whatever the OS colour scheme: background = reading background, text >= 4.5:1, icons >= 3:1.
 * The PC bottom bar keeps following the reading theme too (no change there).
 */
import { devices, expect, test, type Locator, type Page } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { FIXTURE_ORIGIN, READER_ORIGIN } from '../support/ports';
import { fixtureByTitle } from '../support/fixtures';
import {
  READING,
  chooseTheme,
  contrast,
  enterAsAdmin,
  luminance,
  over,
  resetDemo,
  type Rgba,
  type Theme,
} from '../gaps2/support';

const THEMES: Theme[] = ['light', 'sepia', 'dark'];
const PHONE_ORIGIN = READER_ORIGIN;
const SCHEMES = ['light', 'dark'] as const;
const BOOKS = [
  ['EPUB', 'Dracula'],
  ['PDF', 'Thinking in Systems'],
] as const;

/** Any CSS colour (rgb, color(srgb ...), color-mix ...) as 8-bit rgba, evaluated through a canvas pixel. */
async function rgba(page: Page, css: string): Promise<Rgba> {
  const px = await page.evaluate((c) => {
    const ctx = document.createElement('canvas').getContext('2d', { willReadFrequently: true })!;
    ctx.clearRect(0, 0, 1, 1);
    ctx.fillStyle = '#000';
    ctx.fillStyle = c;
    ctx.fillRect(0, 0, 1, 1);
    return Array.from(ctx.getImageData(0, 0, 1, 1).data);
  }, css);
  return [px[0], px[1], px[2], px[3] / 255];
}

/** Text colour of the element with the opacity of it and its ancestors, composed over `bg`. */
async function textOn(page: Page, l: Locator, bg: Rgba): Promise<Rgba> {
  const r = await l.evaluate((n) => {
    let opacity = 1;
    for (let e: Element | null = n; e; e = e.parentElement) opacity *= Number(getComputedStyle(e).opacity);
    return { color: getComputedStyle(n).color, opacity };
  });
  const c = await rgba(page, r.color);
  c[3] *= r.opacity;
  return over(c, bg);
}

const barBackground = async (page: Page, bar: Locator): Promise<Rgba> =>
  rgba(page, await bar.evaluate((n) => getComputedStyle(n).backgroundColor));

let books: Awaited<ReturnType<typeof resetDemo>>;

/** Phone layout: the reader with the test host (as the T1 steps open it): no HTTP host, so `.bar-phone`. */
async function openPhone(page: Page, title: string): Promise<void> {
  const book = fixtureByTitle(title);
  const info = {
    id: book.id,
    format: book.format,
    title: book.title,
    author: book.author,
    fileUrl: `${FIXTURE_ORIGIN}/${book.file}`,
    hasText: null,
  };
  await page.addInitScript((seed) => ((window as unknown as { __leggioSeed: unknown }).__leggioSeed = seed), {
    books: [info],
    states: [],
  });
  await page.goto(`${PHONE_ORIGIN}/?book=${book.id}&host=test`);
  await expect(page.getByTestId('reader-view')).toBeVisible();
  await expect(page.locator('.bar-phone')).toBeVisible();
}

async function openPc(page: Page, title: string): Promise<void> {
  await page.goto(`/reader/?book=${encodeURIComponent((await demo.book(title)).id)}`);
  await expect(page.getByTestId('reader-view')).toBeVisible();
  await expect(page.locator('.bar-pc')).toBeVisible();
}

test.describe('phone layout (Pixel 7, touch)', () => {
  {
    const { defaultBrowserType, ...pixel } = devices['Pixel 7'];
    void defaultBrowserType;
    test.use(pixel);
  }

  for (const scheme of SCHEMES) {
    for (const theme of THEMES) {
      for (const [format, title] of BOOKS) {
        test(`${format}, OS ${scheme}, reading theme ${theme}: the bottom bar follows the reading theme`, async ({
          page,
        }) => {
          await page.emulateMedia({ colorScheme: scheme });
          await openPhone(page, title);
          await chooseTheme(page, theme);
          const bar = page.locator('.bar-phone');
          const bg = await barBackground(page, bar);
          const want = READING[theme].background.match(/\d+/g)!.map(Number);

          // (a) background = reading background
          expect.soft(bg.slice(0, 3), 'bar background').toEqual(want);
          // (d) light and sepia bars are light
          if (theme !== 'dark') expect.soft(luminance(bg), 'bar luminance').toBeGreaterThan(0.5);

          // (b) the progress line is readable text
          const info = bar.locator('.bar-info');
          const text = await textOn(page, info, bg);
          expect.soft(contrast(text, bg), 'bar-info text contrast').toBeGreaterThanOrEqual(4.5);

          // (c) the icon buttons are visible
          const ids = [
            'bookmark-button',
            'annotations-button',
            'note-button',
            'bookmarks-button',
            'zoom-in-button',
            'zoom-out-button',
          ];
          for (const id of ids) {
            const button = bar.getByTestId(id);
            if ((await button.count()) === 0) continue; // zoom buttons exist for PDF only
            const disabled = await button.isDisabled();
            const c = await textOn(page, button, bg);
            expect
              .soft(contrast(c, bg), `${id}${disabled ? ' (disabled)' : ''} contrast`)
              .toBeGreaterThanOrEqual(disabled ? 2 : 3);
          }
        });
      }
    }
  }
});

test.describe('PC layout (1440x900) is unchanged', () => {
  test.use({ viewport: { width: 1440, height: 900 }, hasTouch: false, isMobile: false });
  test.beforeEach(async ({ page }) => {
    books = await resetDemo();
    await enterAsAdmin(page, books.code);
  });

  for (const scheme of SCHEMES) {
    for (const theme of THEMES) {
      test(`OS ${scheme}, reading theme ${theme}: the PC bottom bar background is the reading background`, async ({
        page,
      }) => {
        await page.emulateMedia({ colorScheme: scheme });
        await openPc(page, 'Dracula');
        await chooseTheme(page, theme);
        const bg = await barBackground(page, page.locator('.bar-pc'));
        expect(bg.slice(0, 3)).toEqual(READING[theme].background.match(/\d+/g)!.map(Number));
      });
    }
  }
});
