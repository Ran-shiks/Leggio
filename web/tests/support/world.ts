import { expect, type Page } from '@playwright/test';
import { createBdd, test as base } from 'playwright-bdd';
import type { BookInfo, Locator, ReadingState } from '../../reader/src/host/Host';
import { FIXTURE_ORIGIN } from './ports';
import type { FixtureBook } from './fixtures';

interface HostCall {
  type: 'book.get' | 'state.get' | 'state.save';
  payload: { bookId?: string; locator?: Locator; progression?: number };
  at: number;
}

interface LeggioWindow {
  __leggio?: {
    host: { calls: HostCall[] };
    reader?: {
      visibleText(): string;
      goToPage(n: number): unknown;
      goToFraction(f: number): unknown;
      currentLocator(): Locator | null;
    };
  };
}

export interface LogEntry {
  path: string;
  range: string | null;
  status: number;
  bytesSent: number;
}

/** State shared by the steps of one scenario: the current page, what it seeded and what it observed. */
export class World {
  page: Page;
  book: FixtureBook | null = null;
  states: ReadingState[] = [];
  consoleMessages: string[] = [];
  requestUrls: string[] = [];
  /** Page title before the book was opened. */
  initialTitle = '';
  /** Timestamp (ms) taken just before the book was opened. */
  openedAt = 0;
  expectedChapter = 0;
  /** Number of state.save calls the host had before the last page turn. */
  savesBeforeTurn = 0;

  constructor(page: Page) {
    this.page = page;
    this.watch(page);
  }

  private watch(page: Page): void {
    page.on('console', (msg) => this.consoleMessages.push(msg.text()));
    page.on('pageerror', (err) => this.consoleMessages.push(String(err)));
    page.on('request', (req) => this.requestUrls.push(req.url()));
  }

  /** Seeds the book (and its saved state, if any) and loads the reader, as the host would. */
  async open(book: FixtureBook, state?: ReadingState): Promise<void> {
    this.book = book;
    this.states = state ? [state] : [];
    const info: BookInfo = {
      id: book.id,
      format: book.format,
      title: book.title,
      author: book.author,
      fileUrl: `${FIXTURE_ORIGIN}/${book.file}`,
      hasText: null,
    };
    await this.page.addInitScript(
      (seed) => ((window as unknown as { __leggioSeed: unknown }).__leggioSeed = seed),
      { books: [info], states: this.states },
    );
    await this.page.goto(`/?book=${book.id}&host=test`);
    this.initialTitle = await this.page.title();
  }

  /** Closes the page and opens the book again in a new one, seeded with the last position the host saved. */
  async reopen(): Promise<void> {
    const book = this.book!;
    const saved = (await this.hostCalls()).filter((c) => c.type === 'state.save').at(-1);
    if (!saved?.payload.locator) throw new Error('the host never received a saved position');
    const state: ReadingState = {
      bookId: book.id,
      locator: saved.payload.locator,
      progression: saved.payload.progression ?? 0,
      status: 'reading',
    };
    const context = this.page.context();
    await this.page.close();
    this.page = await context.newPage();
    this.watch(this.page);
    await this.open(book, state);
  }

  async hostCalls(): Promise<HostCall[]> {
    return this.page.evaluate(() => (window as unknown as LeggioWindow).__leggio?.host.calls ?? []);
  }

  async savedCalls(): Promise<HostCall[]> {
    return (await this.hostCalls()).filter((c) => c.type === 'state.save');
  }

  /** Waits for the reader test hooks, then runs `fn` against `window.__leggio.reader`. */
  async reader<T, A = undefined>(
    fn: (reader: NonNullable<NonNullable<LeggioWindow['__leggio']>['reader']>, arg: A) => T,
    arg?: A,
  ): Promise<Awaited<T>> {
    await this.page.waitForFunction(() => (window as unknown as LeggioWindow).__leggio?.reader, null, {
      timeout: 5000,
    });
    const handle = await this.page.evaluateHandle(
      () => (window as unknown as LeggioWindow).__leggio!.reader!,
    );
    return handle.evaluate(fn as never, arg as never) as Promise<Awaited<T>>;
  }

  async waitUntilShown(): Promise<void> {
    await expect(this.page.getByTestId('reader-view')).toBeVisible();
  }

  async progressText(): Promise<string> {
    return (await this.page.getByTestId('progress-text').textContent()) ?? '';
  }

  async staticLog(): Promise<LogEntry[]> {
    return (await fetch(`${FIXTURE_ORIGIN}/__log`)).json();
  }

  async clearStaticLog(): Promise<void> {
    await fetch(`${FIXTURE_ORIGIN}/__log`, { method: 'DELETE' });
  }
}

export const test = base.extend<{ world: World }>({
  world: async ({ page }, use) => {
    await use(new World(page));
  },
});

export const { Given, When, Then } = createBdd(test);
