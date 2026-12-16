import { icon } from '../../../shared/components/icons';
import { formatAuthors } from '../../../shared/formatAuthors';
import { t } from '../i18n';
import { el } from '../panels/dom';

export type ReaderView = 'margin' | 'list';

const KEY = 'leggio.readerView';
/** Written together with an explicit choice: a stored view without it is a leftover of the old default and is ignored. */
const CHOSEN_KEY = 'leggio.readerView.v';
const CHOSEN = '2';

/** The view used when the person has not chosen one (UI.md: Margin notes). */
export const DEFAULT_VIEW: ReaderView = 'margin';

/** The view the person chose last; below 1100 px the reader shows the list anyway. */
export function savedView(): ReaderView {
  try {
    const stored = localStorage.getItem(CHOSEN_KEY) === CHOSEN ? localStorage.getItem(KEY) : null;
    return stored === 'margin' || stored === 'list' ? stored : DEFAULT_VIEW;
  } catch {
    return DEFAULT_VIEW;
  }
}

export interface TopBar {
  root: HTMLElement;
  /** Sets "Title · Author". */
  setBook(title: string, author: string): void;
  /** Where the "Notes by ..." toggles of the admin go. */
  overlaySlot: HTMLElement;
  /** The "?" button: keyboard shortcuts. */
  help: HTMLElement;
  /** Calls `listener` with the view chosen with the segmented toggle. */
  onView(listener: (view: ReaderView) => void): void;
}

function iconButton(button: HTMLElement, name: Parameters<typeof icon>[0], label: string): void {
  button.replaceChildren(icon(name));
  button.ariaLabel = label;
  button.title = label;
}

/**
 * The top bar of the PC reader: back, "title · author", the Margin notes | List toggle, the admin's "Notes by ..."
 * toggles, contents, search and Aa. The three panel buttons are the existing ones, so their test ids stay.
 */
export function createTopBar(buttons: {
  toc: HTMLElement;
  search: HTMLElement;
  settings: HTMLElement;
}): TopBar {
  const root = el('header', 'reader-topbar');
  root.className = 'topbar';
  const back = el('a', 'reader-back');
  back.href = '/';
  back.className = 'icon-button';
  back.ariaLabel = t('topbar.back');
  back.title = t('topbar.back');
  back.append(icon('back'));
  const title = el('span', 'reader-title');
  title.className = 'topbar-title';
  const heading = el('h1');
  const name = el('span', 'reader-book-title');
  const author = el('span', 'reader-book-author');
  heading.append(name, author);
  title.append(heading);

  const segmented = el('div', 'view-toggle');
  segmented.className = 'segmented';
  segmented.setAttribute('role', 'group');
  segmented.ariaLabel = t('view.label');
  const choose = (view: ReaderView, testId: string, label: string): HTMLButtonElement => {
    const b = el('button', testId);
    b.append(icon('check'), el('span', undefined, label));
    b.ariaPressed = 'false';
    b.dataset.view = view;
    return b;
  };
  const margin = choose('margin', 'view-margin', t('view.margin'));
  const list = choose('list', 'view-list', t('view.list'));
  segmented.append(margin, list);

  const overlaySlot = el('div');
  overlaySlot.className = 'overlay-toggles';

  iconButton(buttons.toc, 'list', t('toc.button'));
  iconButton(buttons.search, 'search', t('search.button'));
  buttons.settings.replaceChildren(el('span', undefined, 'Aa'));
  buttons.settings.ariaLabel = t('settings.button');
  buttons.settings.title = t('settings.button');
  buttons.settings.className = 'text-icon';
  for (const b of [buttons.toc, buttons.search]) b.className = 'icon-button';

  const help = el('button', 'help-button', '?');
  help.className = 'text-icon';
  help.ariaLabel = t('help.title');
  help.title = t('help.title');

  const spacer = el('span');
  spacer.className = 'spacer';
  root.append(
    back,
    title,
    spacer,
    segmented,
    overlaySlot,
    buttons.toc,
    buttons.search,
    buttons.settings,
    help,
  );

  const listeners: Array<(view: ReaderView) => void> = [];
  const show = (view: ReaderView): void => {
    margin.ariaPressed = String(view === 'margin');
    list.ariaPressed = String(view === 'list');
  };
  show(savedView());
  for (const b of [margin, list])
    b.onclick = () => {
      const view = b.dataset.view as ReaderView;
      try {
        localStorage.setItem(KEY, view);
        localStorage.setItem(CHOSEN_KEY, CHOSEN);
      } catch {
        /* storage not available */
      }
      show(view);
      listeners.forEach((l) => l(view));
    };

  return {
    root,
    overlaySlot,
    help,
    setBook(bookTitle, rawAuthor) {
      const bookAuthor = formatAuthors(rawAuthor);
      name.textContent = bookTitle;
      author.textContent = bookAuthor ? ` · ${bookAuthor}` : '';
      document.title = bookAuthor ? `${bookTitle} · ${bookAuthor}` : bookTitle;
    },
    onView: (l) => listeners.push(l),
  };
}
