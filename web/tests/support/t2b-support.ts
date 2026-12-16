/** Shared helpers of the T2 web tests B (contents, search, settings). Hooks are documented in the design notes. */
import { expect, type Page } from '@playwright/test';
import type { ReaderSettings } from '../../reader/src/host/Host';
import type { FixtureBook } from './fixtures';
import type { World } from './world';

/** Fixture books that fixtures.ts (locked) does not list. */
export const EMMA: FixtureBook = {
  id: 'emma',
  format: 'epub',
  title: 'Emma',
  author: 'Jane Austen',
  file: 'emma.epub',
};
export const SCANNED_50: FixtureBook = {
  id: 'scanned',
  format: 'pdf',
  title: 'scanned.pdf',
  author: '',
  file: 'scanned.pdf',
  pages: 50,
};

/** Concrete colours of the three themes: the `--reader-*` tokens of docs/design/UI.md (Light #FFFCF7 / #211A15,
 *  Sepia #F4ECD8 / #4E3B2A, Dark #14110F / #DDD3C8). */
export const THEME_COLORS = {
  light: { background: 'rgb(255, 252, 247)', text: 'rgb(33, 26, 21)' },
  dark: { background: 'rgb(20, 17, 15)', text: 'rgb(221, 211, 200)' },
  sepia: { background: 'rgb(244, 236, 216)', text: 'rgb(78, 59, 42)' },
} as const;
export type ThemeName = keyof typeof THEME_COLORS;

export const BASE_FONT_PX = 16;

export interface Margins {
  left: number;
  right: number;
  top: number;
  bottom: number;
}

/** Per-scenario memory of the t2b steps. */
export interface T2bState {
  anchor: string;
  zoomBaselineWidth: number;
  marginBaseline: number;
  cropBaseline: Margins | null;
}
const states = new WeakMap<World, T2bState>();
export function t2b(world: World): T2bState {
  let s = states.get(world);
  if (!s) {
    s = { anchor: '', zoomBaselineWidth: 0, marginBaseline: 0, cropBaseline: null };
    states.set(world, s);
  }
  return s;
}

/** Makes the reader boot with these saved settings (`window.__leggioSeed.settings`), whatever else is seeded. */
export async function seedSettings(page: Page, settings: ReaderSettings): Promise<void> {
  await page.addInitScript((s) => {
    let seed: unknown;
    Object.defineProperty(window, '__leggioSeed', {
      configurable: true,
      get: () => seed,
      set: (v) => (seed = { ...(v as object), settings: s }),
    });
  }, settings);
}

export function exactly(label: string): RegExp {
  return new RegExp(`^\\s*${label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\s*$`);
}

export function norm(text: string): string {
  return text.replace(/\s+/g, ' ').trim();
}

/** Computed style of the first non-empty paragraph of the book document (EPUB), wherever its frame is. */
export async function paragraphStyle(page: Page) {
  for (const frame of page.frames()) {
    const style = await frame
      .evaluate(() => {
        const p = document.querySelector('p');
        if (!p || !p.textContent?.trim()) return null;
        const cs = getComputedStyle(p);
        return {
          color: cs.color,
          fontFamily: cs.fontFamily,
          fontSizePx: parseFloat(cs.fontSize),
          lineHeightPx: parseFloat(cs.lineHeight),
          bodyBackground: getComputedStyle(document.body).backgroundColor,
        };
      })
      .catch(() => null);
    if (style) return style;
  }
  return null;
}

export async function openSettings(page: Page): Promise<void> {
  if (!(await page.getByTestId('settings-panel').isVisible())) {
    await page.getByTestId('settings-button').click();
  }
  await expect(page.getByTestId('settings-panel')).toBeVisible();
}

export async function closeSettings(page: Page): Promise<void> {
  if (await page.getByTestId('settings-panel').isVisible()) await page.getByTestId('settings-close').click();
  await expect(page.getByTestId('settings-panel')).toBeHidden();
}

/** Types a number into a settings input and commits it (change event). */
export async function setNumber(page: Page, testId: string, value: number): Promise<void> {
  const input = page.getByTestId(testId);
  await input.fill(String(value));
  await input.press('Enter');
}

export async function lastSavedSettings(page: Page): Promise<ReaderSettings> {
  const calls = await page.evaluate(
    () =>
      (window as unknown as { __leggio: { host: { calls: { type: string; payload: unknown }[] } } }).__leggio
        .host.calls,
  );
  const saved = calls.filter((c) => c.type === 'settings.save').at(-1);
  if (!saved) throw new Error('the host never received settings.save');
  return (saved.payload as { settings: ReaderSettings }).settings;
}

/** White bands around the drawn content of the PDF page canvas, as fractions of its width/height. */
export async function pdfWhiteMargins(page: Page): Promise<Margins> {
  const canvas = page.getByTestId('pdf-page-canvas');
  await expect(canvas).toHaveAttribute('data-rendered', 'true');
  return canvas.evaluate((el) => {
    const c = el as HTMLCanvasElement;
    const { width, height } = c;
    const data = c.getContext('2d')!.getImageData(0, 0, width, height).data;
    let minX = width,
      maxX = -1,
      minY = height,
      maxY = -1;
    for (let y = 0; y < height; y++) {
      for (let x = 0; x < width; x++) {
        const i = (y * width + x) * 4;
        const inked = data[i + 3] > 10 && (data[i] < 200 || data[i + 1] < 200 || data[i + 2] < 200);
        if (inked) {
          if (x < minX) minX = x;
          if (x > maxX) maxX = x;
          if (y < minY) minY = y;
          if (y > maxY) maxY = y;
        }
      }
    }
    if (maxX < 0) return { left: 1, right: 1, top: 1, bottom: 1 };
    return {
      left: minX / width,
      right: (width - 1 - maxX) / width,
      top: minY / height,
      bottom: (height - 1 - maxY) / height,
    };
  });
}

export async function pdfCanvasWidth(page: Page): Promise<number> {
  const canvas = page.getByTestId('pdf-page-canvas');
  await expect(canvas).toHaveAttribute('data-rendered', 'true');
  return (await canvas.boundingBox())!.width;
}
