/** Helpers of the "Browser gaps 2" specs: the admin in a browser, colours and contrast, selecting text in a PDF. */
import { expect, type Locator, type Page } from '@playwright/test';
import { demo, highlightOnPhone, type PhoneBook } from '../support/t3-demo';

export const VIEWPORT = { width: 1440, height: 900 };

/** `--reader-*` tokens of docs/design/UI.md. */
export const READING = {
  light: { background: 'rgb(255, 252, 247)', text: 'rgb(33, 26, 21)' },
  sepia: { background: 'rgb(244, 236, 216)', text: 'rgb(78, 59, 42)' },
  dark: { background: 'rgb(20, 17, 15)', text: 'rgb(221, 211, 200)' },
} as const;
export type Theme = keyof typeof READING;

/** Fresh demo server plus the two extra books of make_fixtures_ui.py. */
export async function resetDemo(): Promise<{ code: string; wrapped: PhoneBook; authors: PhoneBook }> {
  const { code } = await demo.reset();
  await demo.importFixture('wrapped-lines.pdf');
  await demo.importFixture('semicolon-authors.epub');
  return { code, wrapped: await demo.book('Wrapped Lines'), authors: await demo.book('Semicolon Authors') };
}

/** The browser is connected as the admin (a trusted device and a session cookie), as the T3 steps do it. */
export async function enterAsAdmin(page: Page, code: string): Promise<void> {
  const d = await demo.trustedDevice('Browser gaps 2');
  await page.addInitScript(
    ([id, secret]) => {
      localStorage.setItem('leggio.deviceId', id);
      localStorage.setItem('leggio.deviceSecret', secret);
    },
    [d.deviceId, d.deviceSecret],
  );
  const res = await page.request.post('/api/v1/auth/join', {
    data: { code, deviceId: d.deviceId, deviceSecret: d.deviceSecret },
  });
  expect(res.status(), await res.text()).toBe(200);
}

export async function openReader(page: Page, bookId: string): Promise<void> {
  await page.goto(`/reader/?book=${encodeURIComponent(bookId)}`);
  await expect(page.getByTestId('reader-view')).toBeVisible();
  await expect(page.getByTestId('reader-topbar')).toBeVisible();
}

export async function chooseTheme(page: Page, theme: Theme): Promise<void> {
  await page.getByTestId('settings-button').click();
  await page.getByTestId(`settings-theme-${theme}`).click();
  await expect(page.locator('html')).toHaveAttribute('data-reading-theme', theme);
  await page.keyboard.press('Escape');
}

export async function showListAndOpenPanel(page: Page): Promise<Locator> {
  const list = page.getByTestId('view-list');
  if ((await list.getAttribute('aria-pressed')) !== 'true') await list.click();
  const panel = page.getByTestId('annotations-panel');
  await expect(async () => {
    if (!(await panel.isVisible())) await page.getByTestId('annotations-button').click();
    await expect(panel).toBeVisible({ timeout: 1000 });
  }).toPass();
  return panel;
}

export const box = async (l: Locator) => {
  const b = await l.boundingBox();
  if (!b) throw new Error('element has no box');
  return b;
};

// ---- colours and WCAG contrast (computed here, in the test) ----
export type Rgba = [number, number, number, number];
export function parseColour(css: string): Rgba {
  const m = css.match(/rgba?\(([^)]+)\)/);
  if (!m) throw new Error(`not an rgb colour: ${css}`);
  const p = m[1]
    .split(/[ ,/]+/)
    .filter(Boolean)
    .map(Number);
  return [p[0], p[1], p[2], p[3] ?? 1];
}
export const over = (fg: Rgba, bg: Rgba): Rgba => {
  const a = fg[3];
  return [0, 1, 2].map((i) => fg[i] * a + bg[i] * (1 - a)).concat(1) as Rgba;
};
const channel = (v: number): number => {
  const s = v / 255;
  return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
};
export const luminance = (c: Rgba): number =>
  0.2126 * channel(c[0]) + 0.7152 * channel(c[1]) + 0.0722 * channel(c[2]);
export function contrast(a: Rgba, b: Rgba): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

/** Background actually seen behind the element (first non-transparent ancestor, alphas composed) and its text colour. */
export async function seen(
  l: Locator,
): Promise<{ background: Rgba; color: Rgba; backgroundCss: string; colorCss: string }> {
  const r = await l.evaluate((node) => {
    const layers: string[] = [];
    for (let e: Element | null = node; e; e = e.parentElement) {
      layers.push(getComputedStyle(e).backgroundColor);
      if (!/rgba\(.*, 0\)|transparent/.test(layers[layers.length - 1])) break;
    }
    const cs = getComputedStyle(node);
    let opacity = 1;
    for (let e: Element | null = node; e; e = e.parentElement) opacity *= Number(getComputedStyle(e).opacity);
    return { layers, color: cs.color, opacity, own: cs.backgroundColor };
  });
  let background: Rgba = [255, 255, 255, 1];
  for (const layer of r.layers.reverse())
    if (!/transparent/.test(layer)) background = over(parseColour(layer), background);
  const c = parseColour(r.color);
  c[3] *= r.opacity;
  return { background, color: over(c, background), backgroundCss: r.own, colorCss: r.color };
}

/** Selects, in the PDF text layer, from the start of `from` to the end of `to` (they may lie on different lines),
 *  as a mouse drag would, and fires pointerup/mouseup. */
export async function selectAcrossLines(page: Page, from: string, to: string): Promise<void> {
  await expect
    .poll(() => page.getByTestId('reader-view').evaluate((v, t) => (v.textContent ?? '').includes(t), to))
    .toBe(true);
  await page.getByTestId('reader-view').evaluate(
    (root, { from, to }) => {
      const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
      const range = document.createRange();
      let started = false;
      for (let n = walker.nextNode() as Text | null; n; n = walker.nextNode() as Text | null) {
        if (!started) {
          const i = n.data.indexOf(from);
          if (i >= 0) {
            range.setStart(n, i);
            started = true;
          }
        }
        if (started) {
          const j = n.data.indexOf(to);
          if (j >= 0) {
            range.setEnd(n, j + to.length);
            break;
          }
        }
      }
      if (range.collapsed) throw new Error('phrases not found in the text layer');
      const selection = document.getSelection()!;
      selection.removeAllRanges();
      selection.addRange(range);
      const rects = range.getClientRects();
      const last = rects[rects.length - 1];
      const init = { bubbles: true, cancelable: true, clientX: last.right, clientY: last.bottom };
      const target = range.endContainer.parentElement ?? document.body;
      target.dispatchEvent(new PointerEvent('pointerup', { ...init, pointerType: 'mouse' }));
      target.dispatchEvent(new MouseEvent('mouseup', init));
    },
    { from, to },
  );
}

export const WRAPPED_FROM = 'approaches are the most';
export const WRAPPED_TO = 'cannot do alone.';

/** Highlights the three-line passage of wrapped-lines.pdf with colour 1 (key "1") and returns the highlight pieces. */
export async function highlightWrapped(page: Page): Promise<Locator> {
  await selectAcrossLines(page, WRAPPED_FROM, WRAPPED_TO);
  await page.keyboard.press('1');
  const pieces = page.locator('[data-testid^="highlight-"]');
  await expect(pieces.first()).toBeVisible();
  return pieces;
}

/** Five highlights, colours 1..5, on page 1 of wrapped-lines.pdf, saved on the phone (their names are the point). */
export async function seedFiveColours(bookId: string): Promise<void> {
  const quotes = [
    'approaches are the most',
    'appropriate for the task',
    'difficult to combine tools',
    'need to do something',
    'single tool cannot',
  ];
  for (const [i, exact] of quotes.entries())
    await demo.saveAnnotation(
      highlightOnPhone(
        bookId,
        {
          v: 1,
          kind: 'highlight',
          epub: null,
          pdf: { page: 1 },
          progression: 0,
          quote: { exact, prefix: '', suffix: '' },
        },
        exact,
        i + 1,
      ),
    );
}

/** Relative luminance (0 black .. 1 white) of the darkest pixel of a screenshot of `clip`: dark text stays near 0. */
export async function darkestLuminance(
  page: Page,
  clip: { x: number; y: number; width: number; height: number },
): Promise<number> {
  const png = (await page.screenshot({ clip })).toString('base64');
  return page.evaluate(async (data) => {
    const img = new Image();
    img.src = `data:image/png;base64,${data}`;
    await img.decode();
    const canvas = document.createElement('canvas');
    canvas.width = img.width;
    canvas.height = img.height;
    const ctx = canvas.getContext('2d')!;
    ctx.drawImage(img, 0, 0);
    const px = ctx.getImageData(0, 0, img.width, img.height).data;
    let min = 1;
    for (let i = 0; i < px.length; i += 4)
      min = Math.min(min, (0.2126 * px[i] + 0.7152 * px[i + 1] + 0.0722 * px[i + 2]) / 255);
    return min;
  }, png);
}
