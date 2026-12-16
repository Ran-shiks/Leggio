import type { BookInfo, Host, Locator, ReaderSettings } from '../host/Host';
import { t } from '../i18n';
import type { SettingsController } from '../settings/SettingsController';
import type { BookReader, Progress, ReaderPosition } from './BookReader';

export function progressText(p: Progress): string {
  if (p.kind === 'pdf') return t('progress.pdf', { page: p.page, total: p.total });
  return p.chapter
    ? t('progress.epub', { percent: p.percent, chapter: p.chapter })
    : t('progress.epubNoChapter', { percent: p.percent });
}

/** Wires one BookReader to the page controls, the progress text and the host (saves on every move). */
export class ReaderController {
  private markOpen!: () => void;
  private readonly opened = new Promise<void>((resolve) => (this.markOpen = resolve));

  /** Set by main.ts: reading settings of this device (contents, search and settings live in their own modules). */
  settings: SettingsController | null = null;

  constructor(
    private readonly host: Host,
    private readonly reader: BookReader,
    private readonly progressEl: HTMLElement,
  ) {}

  async start(book: BookInfo, container: HTMLElement): Promise<void> {
    const state = await this.host.getState(book.id);
    this.reader.onPosition((position) => {
      this.progressEl.textContent = progressText(position.progress);
      void this.save(book.id, position);
    });
    await this.reader.open(book, container, state?.locator ?? null);
    this.markOpen();
  }

  private save(bookId: string, position: ReaderPosition): Promise<void> {
    return this.host.saveState(bookId, position.locator, position.locator.progression);
  }

  next = async () => (await this.opened, this.reader.next());
  prev = async () => (await this.opened, this.reader.prev());

  /** Set by main.ts: keyboard shortcuts of the PC (US-3.09). Gets `typing` = focus is in a text field; true means handled. */
  shortcuts: ((e: KeyboardEvent, typing: boolean) => boolean) | null = null;

  handleKey = (e: KeyboardEvent): void => {
    const target = e.target as HTMLElement | null;
    const typing =
      ['INPUT', 'TEXTAREA', 'SELECT'].includes(target?.tagName ?? '') || !!target?.isContentEditable;
    if (this.shortcuts?.(e, typing) || typing) return;
    if (e.key === 'ArrowRight') void this.next();
    else if (e.key === 'ArrowLeft') void this.prev();
  };

  /** Hooks for tests and for the host shell (the design notes). */
  api() {
    return {
      visibleText: () => this.reader.visibleText(),
      goToPage: async (n: number) => (await this.opened, this.reader.goToPage(n)),
      goToFraction: async (f: number) => (await this.opened, this.reader.goToFraction(f)),
      currentLocator: (): Locator | null => this.reader.current()?.locator ?? null,
      markedText: (): string[] => this.reader.markedText(),
      textBounds: () => this.reader.textBounds(),
      applySettings: async (partial: Partial<ReaderSettings>) => {
        await this.opened;
        await this.settings?.apply(partial);
      },
    };
  }

  wireKeys(): void {
    document.addEventListener('keydown', this.handleKey);
    this.reader.onKey(this.handleKey);
  }
}
