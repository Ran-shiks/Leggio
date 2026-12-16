/**
 * Helpers shared by the T2 annotation steps (agent A). Hooks they rely on are documented in
 * the design notes, section "T2 hooks (annotations)".
 */
import { expect, type Locator as PwLocator, type Page } from '@playwright/test';
import type { Annotation, Locator } from '../../reader/src/host/Host';
import { fixtureByTitle } from './fixtures';
import type { World } from './world';

export interface RenderedHighlight {
  id: string;
  colour: number;
  text: string;
}

interface T2Reader {
  visibleText(): string;
  goToPage(n: number): unknown;
  goToFraction(f: number): unknown;
  currentLocator(): Locator | null;
  highlights(): RenderedHighlight[];
  applySettings(settings: Record<string, unknown>): Promise<void> | void;
}

interface T2Window {
  __leggio?: { host: { storedAnnotations(bookId: string): Annotation[] } };
}

/** Where, in 0..1, each quote used by the T2 stories lies in dracula.epub (features/fixtures/README.md). */
const QUOTE_HINT: Record<string, number> = {
  'The castle is a veritable prison': 0.18,
  'I am the last of my race': 0.11,
  'Listen to them': 0.07,
  'Listen to them, the children of the night': 0.07,
};

export const normalise = (s: string): string => s.replace(/\s+/g, ' ').trim();

/** Last quote a step mentioned: "the highlight" in a later step means this one. */
const lastQuotes = new WeakMap<World, string>();
export const rememberQuote = (world: World, quote: string): void => void lastQuotes.set(world, quote);
export function lastQuote(world: World): string {
  const quote = lastQuotes.get(world);
  if (!quote) throw new Error('no highlight has been mentioned yet in this scenario');
  return quote;
}

export async function reader<T, A = undefined>(
  world: World,
  fn: (r: T2Reader, arg: A) => T,
  arg?: A,
): Promise<Awaited<T>> {
  return world.reader(fn as never, arg as never) as Promise<Awaited<T>>;
}

export async function storedAnnotations(world: World): Promise<Annotation[]> {
  return world.page.evaluate(
    (id) => (window as unknown as T2Window).__leggio!.host.storedAnnotations(id),
    world.book!.id,
  );
}

export async function liveHighlightFor(world: World, quote: string): Promise<Annotation | undefined> {
  return (await storedAnnotations(world)).find(
    (a) => a.kind === 'highlight' && a.deletedAt === null && a.quote === quote,
  );
}

/** Polls until the host holds a live highlight with this quote; returns it. */
export async function highlightFor(world: World, quote: string): Promise<Annotation> {
  await expect.poll(async () => (await liveHighlightFor(world, quote)) !== undefined).toBe(true);
  return (await liveHighlightFor(world, quote))!;
}

/** Locator (in the first frame that has it); polls for up to the expect timeout. */
export async function inFrames(world: World, selector: string): Promise<PwLocator> {
  let found: PwLocator | null = null;
  await expect
    .poll(
      async () => {
        for (const frame of world.page.frames()) {
          const candidate = frame.locator(selector);
          if ((await candidate.count().catch(() => 0)) > 0) {
            found = candidate;
            return true;
          }
        }
        return false;
      },
      { message: `no element matches ${selector} in any frame` },
    )
    .toBe(true);
  return found!;
}

export async function countInFrames(world: World, selector: string): Promise<number> {
  let total = 0;
  for (const frame of world.page.frames())
    total += await frame
      .locator(selector)
      .count()
      .catch(() => 0);
  return total;
}

/** Turns pages until the quote is on the page shown (EPUB), searching outwards from where the story puts it. */
export async function ensureQuoteVisible(world: World, quote: string): Promise<void> {
  if (world.book!.format === 'pdf') {
    await expect.poll(() => reader(world, (r) => r.visibleText())).toContain(quote);
    return;
  }
  const shown = async () => normalise(await reader(world, (r) => r.visibleText())).includes(quote);
  if (await shown()) return;
  const hint = QUOTE_HINT[quote] ?? 0.5;
  for (let d = 0; d <= 1; d += 0.004) {
    for (const f of d === 0 ? [hint] : [hint + d, hint - d]) {
      if (f < 0 || f > 1) continue;
      await reader(world, (r, x: number) => r.goToFraction(x), f);
      if (await shown()) return;
    }
  }
  throw new Error(`the quote "${quote}" was not found anywhere in the book`);
}

/**
 * Selects `quote` with the standard Selection API in whichever frame contains it (the EPUB iframe, or the
 * PDF text layer inside [data-testid=reader-view]), then fires pointerup/mouseup like a finger or mouse
 * releasing the selection. `selectionchange` is fired by the browser itself.
 */
export async function selectQuote(world: World, quote: string): Promise<void> {
  await ensureQuoteVisible(world, quote);
  let selected = false;
  for (const frame of world.page.frames()) {
    const isTop = frame === world.page.mainFrame();
    selected = await frame
      .evaluate(
        ({ quote, isTop }) => {
          const root = isTop ? document.querySelector('[data-testid="reader-view"]') : document.body;
          if (!root) return false;
          const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
          const nodes: Text[] = [];
          let full = '';
          for (let n = walker.nextNode(); n; n = walker.nextNode()) {
            if ((n as Text).parentElement?.closest('script, style')) continue;
            nodes.push(n as Text);
            full += (n as Text).data;
          }
          const start = full.indexOf(quote);
          if (start < 0) return false;
          const end = start + quote.length;
          let offset = 0;
          const range = document.createRange();
          for (const node of nodes) {
            const next = offset + node.data.length;
            if (start >= offset && start < next) range.setStart(node, start - offset);
            if (end > offset && end <= next) range.setEnd(node, end - offset);
            offset = next;
          }
          const selection = document.getSelection()!;
          selection.removeAllRanges();
          selection.addRange(range);
          const rects = range.getClientRects();
          const last = rects[rects.length - 1] ?? range.getBoundingClientRect();
          const init = { bubbles: true, cancelable: true, clientX: last.right, clientY: last.bottom };
          const target = range.endContainer.parentElement ?? document.body;
          target.dispatchEvent(new PointerEvent('pointerup', { ...init, pointerType: 'mouse' }));
          target.dispatchEvent(new MouseEvent('mouseup', init));
          return true;
        },
        { quote, isTop },
      )
      .catch(() => false);
    if (selected) break;
  }
  expect(selected, `could not select "${quote}" on the page shown`).toBe(true);
  rememberQuote(world, quote);
}

export const menu = (world: World) => world.page.getByTestId('annotation-menu');

export async function chooseColour(world: World, colour: number): Promise<void> {
  await menu(world).getByTestId(`colour-${colour}`).click();
}

export async function highlightQuote(world: World, quote: string, colour: number): Promise<void> {
  if (!world.book) await openBook(world, 'Dracula');
  await selectQuote(world, quote);
  await chooseColour(world, colour);
  await expectHighlighted(world, quote, colour);
}

/** The quote is drawn, exactly, as one highlight of this colour (colour omitted: any colour). */
export async function expectHighlighted(world: World, quote: string, colour?: number): Promise<void> {
  await ensureQuoteVisible(world, quote);
  await expect
    .poll(async () => {
      const list = await reader(world, (r) => r.highlights());
      return list.some((h) => normalise(h.text) === quote && (colour === undefined || h.colour === colour));
    })
    .toBe(true);
  if (colour === undefined) return;
  const list = await reader(world, (r) => r.highlights());
  const id = list.find((h) => normalise(h.text) === quote)!.id;
  const el = await inFrames(world, `[data-testid="highlight-${id}"][data-colour="${colour}"]`);
  expect(await el.count()).toBeGreaterThan(0);
}

export async function tapHighlight(world: World, quote: string): Promise<void> {
  const annotation = await highlightFor(world, quote);
  const pieces = await inFrames(world, `[data-testid="highlight-${annotation.id}"]`);
  await pieces.first().click();
  await expect(menu(world)).toBeVisible();
}

export async function writeNote(world: World, text: string): Promise<void> {
  await world.page.getByTestId('note-input').fill(text);
  await world.page.getByTestId('note-save').click();
}

export async function openNoteEditor(world: World, quote: string): Promise<void> {
  const annotation = await highlightFor(world, quote);
  await world.page.getByTestId(`note-icon-${annotation.id}`).click();
  await world.page.getByTestId('note-edit').click();
}

/** Makes sure `quote` is highlighted (colour 1 if the step creates it) and has `note`, all through the UI. */
export async function ensureNote(world: World, quote: string, note: string): Promise<void> {
  rememberQuote(world, quote);
  if (!(await liveHighlightFor(world, quote))) await highlightQuote(world, quote, 1);
  await tapHighlight(world, quote);
  await menu(world).getByRole('button', { name: 'Add note', exact: true }).click();
  await writeNote(world, note);
  await expect.poll(async () => (await highlightFor(world, quote)).note).toBe(note);
}

export async function openBook(world: World, title: string): Promise<void> {
  await world.open(fixtureByTitle(title));
  await world.waitUntilShown();
}

export async function openAtFraction(world: World, title: string, percent: number): Promise<void> {
  await openBook(world, title);
  await reader(world, (r, x: number) => r.goToFraction(x), percent / 100);
  await expect(world.page.getByTestId('progress-text')).toHaveText(/\d+%/);
  await expect
    .poll(async () => parseInt((await world.progressText()).match(/(\d+)%/)![1], 10))
    .toBeGreaterThanOrEqual(percent - 3);
}

/** The PC reader opens in "Margin notes"; the docked annotations list needs the "List" view, chosen with the toggle. */
export async function showList(page: Page): Promise<void> {
  const list = page.getByTestId('view-list');
  if ((await list.count()) === 0) return; // the phone layout has no view toggle
  if ((await list.getAttribute('aria-pressed')) !== 'true') await list.click();
  await expect(list).toHaveAttribute('aria-pressed', 'true');
}

/** A fresh browser (nothing stored) shows "Margin notes" selected, not "List". */
export async function expectMarginNotesSelected(page: Page): Promise<void> {
  await expect(page.getByTestId('view-margin')).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByTestId('view-list')).toHaveAttribute('aria-pressed', 'false');
}

export async function openPanel(world: World): Promise<void> {
  await showList(world.page);
  const panel = world.page.getByTestId('annotations-panel');
  if (!(await panel.isVisible().catch(() => false))) {
    await world.page.getByTestId('annotations-button').click();
  }
  await expect(panel).toBeVisible();
}

export function entry(world: World, text: string): PwLocator {
  return world.page
    .getByTestId('annotations-panel')
    .getByTestId('annotation-entry')
    .filter({ has: world.page.getByTestId('entry-title').filter({ hasText: text }) });
}
