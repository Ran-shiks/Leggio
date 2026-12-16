/**
 * "Browser gaps 2" (docs/design/WEB-GAP-2.md, notes: the design notes, section "Browser gaps 2").
 * 1440x900, the admin on the demo server. Every test is red today for the reason in its title and green when fixed.
 */
import { expect, test } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { phonePosition } from '../support/t3-browser';
import {
  READING,
  VIEWPORT,
  box,
  chooseTheme,
  darkestLuminance,
  contrast,
  enterAsAdmin,
  highlightWrapped,
  openReader,
  resetDemo,
  seedFiveColours,
  seen,
  showListAndOpenPanel,
  type Theme,
} from './support';

const AUTHORS_RAW = 'Martin Kleppmann;Chris Riccomini;';
const AUTHORS_SHOWN = 'Martin Kleppmann, Chris Riccomini';

let books: Awaited<ReturnType<typeof resetDemo>>;
test.beforeEach(async ({ page }) => {
  books = await resetDemo();
  await enterAsAdmin(page, books.code);
});

// ---------------------------------------------------------------- gap 1
test.describe('gap 1: bars and content use the full width', () => {
  for (const title of ['Dracula', 'Wrapped Lines']) {
    for (const view of ['margin', 'list'] as const) {
      test(`${title}, ${view} view: panel closed, top bar, bottom bar${view === 'list' ? ' and content' : ''} span the viewport`, async ({
        page,
      }) => {
        await openReader(page, (await demo.book(title)).id);
        if (view === 'list') await page.getByTestId('view-list').click();
        await expect(page.getByTestId('view-' + view)).toHaveAttribute('aria-pressed', 'true');
        // In List view the docked panel is open at first: close it with its button.
        if (await page.getByTestId('annotations-panel').isVisible())
          await page.getByTestId('annotations-button').click();
        await expect(page.getByTestId('annotations-panel')).toBeHidden();
        // The Margin notes view has a 620 px text column by design; in List view the text area is the full width.
        const parts = [
          ['reader-layout', page.getByTestId('reader-layout')],
          ['top bar', page.getByTestId('reader-topbar')],
          ['bottom bar', page.locator('.bar')],
          ...(view === 'list' ? [['content (reader-view)', page.getByTestId('reader-view')]] : []),
        ] as const;
        for (const [name, l] of parts) {
          const b = await box(l);
          expect(b.x, `${name} left`).toBeLessThanOrEqual(1);
          expect(
            b.x + b.width,
            `${name} right edge ${b.x + b.width} of ${VIEWPORT.width}`,
          ).toBeGreaterThanOrEqual(VIEWPORT.width - 1);
        }
      });
    }

    test(`${title}: panel open sits flush right below the top bar, no empty band above it`, async ({
      page,
    }) => {
      await openReader(page, (await demo.book(title)).id);
      const panel = await showListAndOpenPanel(page);
      const top = await box(page.getByTestId('reader-topbar'));
      const p = await box(panel);
      expect(top.x + top.width, 'top bar still spans the window').toBeGreaterThanOrEqual(VIEWPORT.width - 1);
      expect(p.x + p.width, 'panel right edge').toBeGreaterThanOrEqual(VIEWPORT.width - 1);
      expect(
        Math.abs(p.y - (top.y + top.height)),
        'panel starts right under the top bar',
      ).toBeLessThanOrEqual(1);
      const content = await box(page.getByTestId('reader-view'));
      expect(
        Math.abs(content.x + content.width - p.x),
        'no gap between content and panel',
      ).toBeLessThanOrEqual(1);
      // What is painted just under the top bar at the right edge belongs to the panel.
      const owned = await page.evaluate(
        ([x, y]) => !!document.elementFromPoint(x, y)?.closest('[data-testid="annotations-panel"]'),
        [VIEWPORT.width - 6, Math.round(top.y + top.height + 4)],
      );
      expect(owned, 'the strip under the top bar at the right edge is the panel').toBe(true);
    });
  }
});

// ---------------------------------------------------------------- gap 2
test.describe('gap 2: reader chrome follows the READING theme, contrast >= 4.5', () => {
  const cases: Array<[string, 'dark' | 'light', Theme]> = [
    ['Dracula', 'dark', 'light'],
    ['Dracula', 'dark', 'sepia'],
    ['Dracula', 'light', 'dark'],
    ['Wrapped Lines', 'dark', 'light'],
  ];
  for (const [title, scheme, theme] of cases) {
    test(`${title}: OS ${scheme}, reading theme ${theme}`, async ({ page }) => {
      await page.emulateMedia({ colorScheme: scheme });
      await openReader(page, (await demo.book(title)).id);
      await chooseTheme(page, theme);
      const want = READING[theme];
      const top = await seen(page.getByTestId('reader-topbar'));
      const bar = await seen(page.locator('.bar'));
      expect(top.backgroundCss, 'top bar background = reading background').toBe(want.background);
      expect(
        bar.backgroundCss === want.background || bar.backgroundCss === 'rgba(0, 0, 0, 0)',
        'bottom bar background',
      ).toBe(true);
      expect(bar.background.slice(0, 3).join(','), 'bottom bar seen background').toBe(
        want.background.match(/\d+/g)!.join(','),
      );
      expect(
        (await seen(page.getByTestId('reader-title'))).colorCss,
        'top bar title colour = reading text',
      ).toBe(want.text);
      const line = await seen(page.getByTestId('bottom-line'));
      expect(contrast(line.color, line.background), 'bottom line text contrast').toBeGreaterThanOrEqual(4.5);
      const buttons = page.locator('.bar button:visible, .topbar button:visible, .topbar a:visible');
      const count = await buttons.count();
      expect(count).toBeGreaterThan(4);
      for (let i = 0; i < count; i++) {
        const s = await seen(buttons.nth(i));
        const name = await buttons
          .nth(i)
          .evaluate((e) => e.getAttribute('data-testid') ?? e.getAttribute('aria-label') ?? e.textContent);
        expect(contrast(s.color, s.background), `icon button ${name}`).toBeGreaterThanOrEqual(4.5);
      }
    });
  }
});

// ---------------------------------------------------------------- gap 3 (browser part)
test('gap 3: the panel text of a PDF highlight over several lines has single spaces, no glued words', async ({
  page,
}) => {
  await openReader(page, books.wrapped.id);
  await highlightWrapped(page);
  const panel = await showListAndOpenPanel(page);
  await expect(panel.getByTestId('annotation-entry').first()).toBeVisible();
  const quote = (await panel.getByTestId('entry-title').first().textContent()) ?? '';
  expect(quote).toContain('approaches are the most appropriate for the task at hand');
  expect(quote).toContain('combine tools when you need to do something');
  expect(quote).not.toMatch(/mostappropriate|youneed/);
  expect(quote).not.toMatch(/ {2}/);
});

// ---------------------------------------------------------------- gap 4
test.describe('gap 4: default view', () => {
  test('a legacy stored "list" that was never chosen opens Margin notes', async ({ page }) => {
    // Key of web/reader/src/boot/pcChrome.ts: 'leggio.readerView' (the old default was stored with no version key).
    await page.addInitScript(
      () => localStorage.getItem('leggio.readerView') ?? localStorage.setItem('leggio.readerView', 'list'),
    );
    await openReader(page, (await demo.book('Dracula')).id);
    await expect(page.getByTestId('view-margin')).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByTestId('view-list')).toHaveAttribute('aria-pressed', 'false');
  });

  test('an explicit choice of List is remembered after a reload', async ({ page }) => {
    await openReader(page, (await demo.book('Dracula')).id);
    await expect(page.getByTestId('view-margin')).toHaveAttribute('aria-pressed', 'true');
    await page.getByTestId('view-list').click();
    await page.reload();
    await expect(page.getByTestId('reader-view')).toBeVisible();
    await expect(page.getByTestId('view-list')).toHaveAttribute('aria-pressed', 'true');
  });
});

// ---------------------------------------------------------------- gap 5
test.describe('gap 5: authors are shown as "A, B"', () => {
  test('library card, continue card and reader top bars', async ({ page }) => {
    const id = books.authors.id;
    expect(books.authors.author, 'data unchanged').toBe(AUTHORS_RAW);
    await demo.readUpTo(id, phonePosition(30, 1), 0.3);
    await page.goto('/#/');
    await expect(page.getByTestId('library-grid')).toBeVisible();
    await expect(page.getByTestId(`continue-card-${id}`), 'continue row has the book').toBeVisible();
    await expect(page.getByTestId(`continue-card-${id}`)).toContainText(AUTHORS_SHOWN);
    await expect(page.getByTestId(`continue-card-${id}`)).not.toContainText(';');
    await expect(page.getByTestId(`book-card-${id}`).getByTestId('book-author')).toHaveText(AUTHORS_SHOWN);
    await openReader(page, id);
    await expect(page.getByTestId('reader-book-author')).toHaveText(` · ${AUTHORS_SHOWN}`);
  });

  test('PDF with the same authors in its metadata: reader top bar', async ({ page }) => {
    await openReader(page, books.wrapped.id);
    await expect(page.getByTestId('reader-book-author')).toHaveText(` · ${AUTHORS_SHOWN}`);
  });
});

// ---------------------------------------------------------------- gap 6
const IT = ['Giallo', 'Verde', 'Blu', 'Rosa', 'Arancione'];
const EN = ['Yellow', 'Green', 'Blue', 'Pink', 'Orange'];
for (const [locale, names] of [
  ['it-IT', IT],
  ['en-US', EN],
] as const) {
  test.describe(`gap 6: default colour names (${locale})`, () => {
    test.use({ locale });
    test(`entries show ${names.join('/')}; a renamed colour keeps its name`, async ({ page }) => {
      await seedFiveColours(books.wrapped.id);
      await openReader(page, books.wrapped.id);
      const panel = await showListAndOpenPanel(page);
      const colours = panel.getByTestId('entry-colour');
      await expect(colours).toHaveCount(5);
      expect((await colours.allTextContents()).sort()).toEqual([...names].sort());
      const rename = await page.request.put('/api/v1/color-labels', {
        data: { colors: { '1': 'Citazione' } },
      });
      expect(rename.status()).toBe(200);
      await page.reload();
      const again = await showListAndOpenPanel(page);
      expect((await again.getByTestId('entry-colour').allTextContents()).sort()).toEqual(
        ['Citazione', ...names.slice(1)].sort(),
      );
    });
  });
}

// ---------------------------------------------------------------- gap 7
for (const [scheme, theme] of [
  ['light', 'light'],
  ['dark', 'light'],
  ['light', 'sepia'],
  ['dark', 'sepia'],
] as const) {
  test(`gap 7: PDF highlight multiplies and the text stays dark (OS ${scheme}, ${theme})`, async ({
    page,
  }) => {
    await page.emulateMedia({ colorScheme: scheme });
    await openReader(page, books.wrapped.id);
    await chooseTheme(page, theme);
    const pieces = await highlightWrapped(page);
    const n = await pieces.count();
    for (let i = 0; i < n; i++)
      expect(await pieces.nth(i).evaluate((e) => getComputedStyle(e).mixBlendMode), `piece ${i}`).toBe(
        'multiply',
      );
    // Deselect and look at the pixels: the glyphs under the highlight are still dark (pdf.js draws them black).
    await page.evaluate(() => document.getSelection()?.removeAllRanges());
    const first = await box(pieces.first());
    const withHighlight = await darkestLuminance(page, first);
    await pieces.evaluateAll((all) => all.forEach((e) => ((e as HTMLElement).style.visibility = 'hidden')));
    const plain = await darkestLuminance(page, first);
    expect(withHighlight, `darkest pixel under the highlight (plain page: ${plain})`).toBeLessThanOrEqual(
      plain + 0.1,
    );
  });
}

// ---------------------------------------------------------------- panel fidelity and help
test.describe('fidelity to target-list-view.png (Italian)', () => {
  test.use({ locale: 'it-IT' });
  test('panel background, entry card, colour dot, "Giallo · Pagina 1", Literata quote', async ({ page }) => {
    await openReader(page, books.wrapped.id);
    await highlightWrapped(page);
    const panel = await showListAndOpenPanel(page);
    const token = await page.evaluate(() => {
      const probe = document.createElement('div');
      probe.style.background = 'var(--color-surface-container)';
      document.body.append(probe);
      const c = getComputedStyle(probe).backgroundColor;
      probe.remove();
      return c;
    });
    expect((await seen(panel)).backgroundCss, 'panel = surfaceContainer').toBe(token);
    const entry = panel.getByTestId('annotation-entry').first();
    expect(
      await entry.getByTestId('entry-dot').evaluate((e) => getComputedStyle(e).backgroundColor),
      'colour dot',
    ).not.toMatch(/rgba\(0, 0, 0, 0\)|transparent/);
    await expect(entry.getByTestId('entry-meta')).toHaveText(/^Giallo · Pagina \d+$/);
    expect(await entry.getByTestId('entry-title').evaluate((e) => getComputedStyle(e).fontFamily)).toContain(
      'Literata',
    );
    const card = await entry.evaluate((e) => {
      const s = getComputedStyle(e);
      return { radius: parseFloat(s.borderTopLeftRadius), bg: s.backgroundColor };
    });
    expect(card.radius, 'entry is a rounded card').toBeGreaterThanOrEqual(8);
  });
});

test('the "?" icon in the top bar opens the keyboard shortcuts', async ({ page }) => {
  await openReader(page, (await demo.book('Dracula')).id);
  const help = page.getByTestId('reader-topbar').getByTestId('help-button');
  await expect(help).toBeVisible();
  await expect(help).toHaveAttribute('aria-label', 'Keyboard shortcuts');
  await help.click();
  const dialog = page.getByRole('dialog', { name: 'Keyboard shortcuts' });
  await expect(dialog).toBeVisible();
  expect(await dialog.locator('kbd').count()).toBeGreaterThanOrEqual(6);
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
});
