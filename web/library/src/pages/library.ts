import { icon } from '../../../shared/components/icons';
import { formatAuthors } from '../../../shared/formatAuthors';
import { api, type BookDto, type ShelfDto } from '../api';
import { el } from '../dom';
import { onEvent } from '../events';
import { t } from '../i18n';
import { isGuest, loadMe, me } from '../session';
import { shell } from '../shell';
import { confirmDelete } from './deleteDialog';
import { createUpload } from './upload';

interface MenuItem {
  testId: string;
  label: string;
  href?: string;
  danger?: boolean;
  run?: () => void | Promise<void>;
}

let closeMenu: (() => void) | undefined;

/** A small popup menu under `anchor`; closes on a choice, Escape or a click elsewhere. */
function openMenu(anchor: HTMLElement, items: MenuItem[]): void {
  closeMenu?.();
  const menu = el('div', undefined, undefined, 'popup-menu');
  menu.setAttribute('role', 'menu');
  for (const item of items) {
    const entry = item.href ? el('a', item.testId, item.label) : el('button', item.testId, item.label);
    if (entry instanceof HTMLAnchorElement) entry.href = item.href!;
    entry.setAttribute('role', 'menuitem');
    if (item.danger) entry.classList.add('danger');
    entry.onclick = (e) => {
      e.stopPropagation();
      closeMenu?.();
      void item.run?.();
    };
    menu.append(entry);
  }
  const host = anchor.parentElement!;
  host.classList.add('menu-host');
  host.append(menu);
  const away = (e: Event): void => {
    if (!menu.contains(e.target as Node)) closeMenu?.();
  };
  const key = (e: KeyboardEvent): void => {
    if (e.key === 'Escape') {
      closeMenu?.();
      anchor.focus();
    }
  };
  setTimeout(() => document.addEventListener('click', away), 0);
  document.addEventListener('keydown', key);
  closeMenu = () => {
    document.removeEventListener('click', away);
    document.removeEventListener('keydown', key);
    menu.remove();
    closeMenu = undefined;
  };
  menu.querySelector<HTMLElement>('[role=menuitem]')?.focus();
}

const STATUSES = ['all', 'reading', 'to_read', 'finished'] as const;
const SORTS = ['last_read', 'title', 'author', 'date_added'] as const;

interface Filters {
  q: string;
  sort: (typeof SORTS)[number];
  status: (typeof STATUSES)[number];
  upload: boolean;
  shelf: string;
}

/** Library grid, search, sort, filters, shelves, upload drop zone (US-3.06, 3.10). */
export async function renderLibrary(root: HTMLElement): Promise<() => void> {
  const main = shell(root, 'library', t('library.title'), { wide: true });
  const head = main.querySelector<HTMLElement>('.page-head')!;
  const filters: Filters = { q: '', sort: 'last_read', status: 'all', upload: false, shelf: '' };
  let stamp = Date.now();
  let shelves: ShelfDto[] = [];
  let ticket = 0;

  const upload = createUpload(() => void refresh(), isGuest());
  const mayUpload = (): boolean => !isGuest() || !!me()?.permissions.canUpload;
  const mayDownload = (): boolean => !isGuest() || !!me()?.permissions.canDownload;
  const search = el('input', 'library-search');
  search.type = 'search';
  search.placeholder = t('library.search');
  search.ariaLabel = t('library.search');
  const searchBox = el('div', undefined, undefined, 'search');
  searchBox.append(icon('search'), search);
  const uploadButton = el('button', 'upload-button', undefined, 'primary');
  uploadButton.append(icon('upload'), el('span', undefined, t('library.upload.button')));
  uploadButton.onclick = () => upload.pick();
  head.append(searchBox, uploadButton);
  const sort = el('button', 'library-sort', undefined, 'menu-chip');
  const shelfChip = el('button', 'shelf-filter', undefined, 'menu-chip');
  sort.ariaHasPopup = 'menu';
  shelfChip.ariaHasPopup = 'menu';
  const continueTitle = el('h2', 'continue-title', t('library.continue'), 'section-title');
  const continueRow = el('div', 'continue-row', undefined, 'continue-row');
  const statusRow = el('div', undefined, undefined, 'chips');
  const grid = el('div', 'library-grid', undefined, 'grid');
  const empty = el('p', 'library-empty', undefined, 'empty-state');
  const noResults = el('p', 'library-no-results', t('library.noResults'), 'empty-state');
  const bar = el('div');
  main.append(bar, continueTitle, continueRow, statusRow, grid, empty, noResults);
  continueTitle.hidden = true;
  continueRow.hidden = true;
  empty.hidden = true;
  noResults.hidden = true;

  const pressed = (button: HTMLElement, on: boolean): void => void (button.ariaPressed = String(on));

  function drawFilters(): void {
    const buttons: HTMLElement[] = STATUSES.map((s) => {
      const b = el('button', `filter-status-${s}`, t(`library.filter.${s}`));
      pressed(b, filters.status === s);
      b.onclick = () => {
        filters.status = s;
        drawFilters();
        void refresh();
      };
      return b;
    });
    const source = el('button', 'filter-source-upload', t('library.filter.upload'));
    pressed(source, filters.upload);
    source.onclick = () => {
      filters.upload = !filters.upload;
      drawFilters();
      void refresh();
    };
    const shelfName = filters.shelf
      ? (shelves.find((s) => s.id === filters.shelf)?.name ?? '')
      : t('library.shelf.current.all');
    shelfChip.textContent = `${t('library.shelf.current', { name: shelfName })} ▾`;
    sort.textContent = `${t('library.sort.current', { name: t(`library.sort.${filters.sort}`) })} ▾`;
    statusRow.replaceChildren(
      shelfChip,
      ...buttons,
      source,
      el('span', undefined, undefined, 'spacer'),
      sort,
    );
  }

  /** Same rule as the phone's CoverPlaceholder: Kotlin `floorMod(id.hashCode(), 6)`. */
  const tone = (id: string): number => {
    let h = 0;
    for (let i = 0; i < id.length; i++) h = (Math.imul(31, h) + id.charCodeAt(i)) | 0;
    return (((h % 6) + 6) % 6) + 1;
  };

  /** Cover with the format label; a missing or broken cover becomes a warm placeholder with title and author. */
  function coverBox(book: BookDto, testId?: string): HTMLElement {
    const box = el('div', undefined, undefined, 'cover-box');
    box.dataset.format = book.format.toUpperCase();
    const placeholder = (): HTMLElement => {
      // Not an <img>: a missing or broken cover must never look like a loaded image.
      const p = el('div', testId, undefined, `cover-placeholder cover-tone-${tone(book.id)}`);
      p.dataset.placeholder = 'true';
      p.setAttribute('role', 'img');
      p.ariaLabel = t('library.cover', { title: book.title });
      p.append(el('span', undefined, book.title), el('small', undefined, formatAuthors(book.author)));
      return p;
    };
    if (book.coverUrl) {
      const img = el('img', testId);
      img.alt = t('library.cover', { title: book.title });
      img.src = `${book.coverUrl}?v=${stamp}`;
      img.onerror = () => {
        img.onerror = null;
        img.replaceWith(placeholder());
      };
      box.append(img);
    } else box.append(placeholder());
    return box;
  }

  const readerUrl = (book: BookDto): string => `/reader/?book=${encodeURIComponent(book.id)}`;

  function continueCard(book: BookDto): HTMLElement {
    const percent = Math.round((book.progression ?? 0) * 100);
    const c = el('article', `continue-card-${book.id}`, undefined, 'continue-card');
    const body = el('div', undefined, undefined, 'continue-body');
    const bar = el('div', `continue-progress-${book.id}`, undefined, 'progress');
    const fill = el('div');
    fill.style.width = `${percent}%`;
    bar.append(fill);
    const go = el('button', `continue-open-${book.id}`, t('library.continueButton'), 'tonal');
    go.onclick = () => void (location.href = readerUrl(book));
    body.append(
      el('div', undefined, book.title, 'continue-title'),
      el('div', undefined, `${formatAuthors(book.author)} · ${percent}%`, 'continue-meta'),
      bar,
      go,
    );
    c.append(coverBox(book), body);
    return c;
  }

  function card(book: BookDto): HTMLElement {
    const open = (): void => void (location.href = readerUrl(book));
    const c = el('article', `book-card-${book.id}`, undefined, 'book');
    c.tabIndex = 0;
    c.onclick = open;
    c.onkeydown = (e) => {
      if (e.target === c && e.key === 'Enter') open();
    };
    c.append(coverBox(book, 'book-cover'));
    if (book.progression !== null) {
      const percent = Math.round(book.progression * 100);
      const bar = el('div', 'book-progress', undefined, 'progress');
      bar.setAttribute('role', 'progressbar');
      bar.ariaValueMin = '0';
      bar.ariaValueMax = '100';
      bar.ariaValueNow = String(percent);
      bar.ariaLabel = t('library.progress', { percent });
      const fill = el('div');
      fill.style.width = `${percent}%`;
      bar.append(fill);
      c.append(bar);
    }
    c.append(el('h3', 'book-title', book.title));
    c.append(el('p', 'book-author', formatAuthors(book.author), 'author'));
    if (book.status === 'finished') c.append(el('p', 'book-finished', t('library.finished'), 'finished'));
    const items: MenuItem[] = [];
    if (mayDownload())
      items.push({
        testId: `book-download-${book.id}`,
        label: t('library.download'),
        href: `/api/v1/books/${encodeURIComponent(book.id)}/file?download=1`,
      });
    if (!isGuest()) {
      items.push(
        {
          testId: `book-details-${book.id}`,
          label: t('library.details'),
          href: `#/books/${encodeURIComponent(book.id)}`,
        },
        {
          testId: `book-delete-${book.id}`,
          label: t('library.delete'),
          danger: true,
          run: async () => {
            if (await confirmDelete(book)) void refresh();
          },
        },
      );
    }
    if (items.length) {
      const menu = el('button', `book-menu-${book.id}`, undefined, 'book-menu-button');
      menu.ariaLabel = t('library.bookMenu');
      menu.ariaHasPopup = 'menu';
      menu.append(icon('more'));
      menu.onclick = (e) => {
        e.stopPropagation();
        openMenu(menu, items);
      };
      c.append(menu);
    }
    return c;
  }

  async function refresh(): Promise<void> {
    const mine = ++ticket;
    stamp = Date.now();
    const [books, list] = await Promise.all([
      api.listBooks({
        q: filters.q.trim(),
        sort: filters.sort,
        status: filters.status === 'all' ? '' : filters.status,
        source: filters.upload ? 'upload' : '',
        shelf: filters.shelf,
      }),
      api.listShelves(),
    ]);
    if (mine !== ticket) return;
    if (!mayUpload()) {
      upload.root.remove();
      uploadButton.hidden = true;
    } else {
      uploadButton.hidden = false;
      if (!upload.root.isConnected) bar.append(upload.root);
    }
    empty.textContent = isGuest() ? t('library.emptyGuest') : t('library.empty');
    if (JSON.stringify(list) !== JSON.stringify(shelves)) {
      shelves = list;
      if (filters.shelf && !shelves.some((s) => s.id === filters.shelf)) filters.shelf = '';
      upload.setShelves(shelves);
      drawFilters();
    }
    grid.replaceChildren(...books.map(card));
    const filtered = !!filters.q.trim() || filters.status !== 'all' || filters.upload || !!filters.shelf;
    // "Continue reading": like the phone, the 5 books opened last, and not while a search or filter is active.
    const reading = filtered
      ? []
      : books
          .filter((b) => b.status === 'reading')
          .sort((a, b) => (b.lastOpenedAt ?? 0) - (a.lastOpenedAt ?? 0))
          .slice(0, 5);
    continueRow.replaceChildren(...reading.map(continueCard));
    continueRow.hidden = continueTitle.hidden = reading.length === 0;
    empty.hidden = books.length > 0 || filtered;
    noResults.hidden = books.length > 0 || !filtered;
  }

  let typing: ReturnType<typeof setTimeout> | undefined;
  search.oninput = () => {
    clearTimeout(typing);
    typing = setTimeout(() => {
      filters.q = search.value;
      void refresh();
    }, 150);
  };
  sort.onclick = () =>
    openMenu(
      sort,
      SORTS.map((key) => ({
        testId: `sort-${key}`,
        label: t(`library.sort.${key}`),
        run: () => {
          filters.sort = key;
          drawFilters();
          void refresh();
        },
      })),
    );
  shelfChip.onclick = () =>
    openMenu(shelfChip, [
      {
        testId: 'shelf-filter-all',
        label: t('library.shelf.all'),
        run: () => {
          filters.shelf = '';
          drawFilters();
          void refresh();
        },
      },
      ...shelves.map((s) => ({
        testId: `shelf-filter-${s.id}`,
        label: s.name,
        run: () => {
          filters.shelf = s.id;
          drawFilters();
          void refresh();
        },
      })),
    ]);

  drawFilters();
  await refresh();
  const stop = onEvent((event) => {
    if (event.name === 'library.changed') void loadMe().then(refresh, refresh);
  });
  return () => {
    stop();
    upload.dispose();
    clearTimeout(typing);
  };
}
