import { createHost } from './boot/hostFactory';
import { notifyChrome } from './host/chrome';
import { createTopBar, savedView, type TopBar } from './boot/pcChrome';
import { wirePcShell } from './boot/pcShell';
import { createShortcutHelp } from './boot/shortcutHelp';
import { mountOfflineBanner } from './offline/OfflineBanner';
import type { Locator } from './host/Host';
import { installCsp } from './boot/csp';
import { t } from './i18n';
import { ICONS, iconButton } from './panels/dom';
import { createSearchPanel } from './search/SearchPanel';
import { SettingsController } from './settings/SettingsController';
import { createSettingsPanel } from './settings/SettingsPanel';
import { createReadingWidth } from './settings/readingWidth';
import { createTocPanel } from './toc/TocPanel';
import { EpubReader } from './reader/EpubReader';
import { PdfReader } from './reader/PdfReader';
import { createZoom } from './zoom/zoom';
import { watchPinch } from './zoom/pinch';
import { tapIsOnPage, watchSwipes } from './reader/swipe';
import { AnnotationFeature } from './annotations/AnnotationFeature';
import { createOverlayFeature } from './annotations/overlay';
import { ReaderController } from './reader/ReaderController';
import './style.css';

function el<K extends keyof HTMLElementTagNameMap>(tag: K, testId?: string, text?: string) {
  const e = document.createElement(tag);
  if (testId) e.dataset.testid = testId;
  if (text) e.textContent = text;
  return e;
}

function showError(app: HTMLElement, message: string): void {
  app.replaceChildren(el('p', 'reader-error', message));
}

/** Who is reading (`GET /me`): the admin gets "Show notes of ...", a guest does not. */
async function pcRole(): Promise<'owner' | 'guest' | null> {
  try {
    const res = await fetch('/api/v1/me', { credentials: 'same-origin' });
    return res.ok ? ((await res.json()) as { role: 'owner' | 'guest' }).role : null;
  } catch {
    return null;
  }
}

async function boot(): Promise<void> {
  document.title = t('app.title');
  const app = document.getElementById('app')!;
  const params = new URLSearchParams(location.search);
  const bookId = params.get('book');
  const hosts = createHost(params);
  if (hosts?.testHost) {
    (window as unknown as { __leggio: unknown }).__leggio = { host: hosts.testHost };
  }
  if (!bookId) return showError(app, t('error.noBook'));
  if (!hosts) return showError(app, t('error.noHost'));
  const pc = hosts.http ?? null;
  let goTo: (locator: Locator) => Promise<void> = async () => undefined;
  if (pc) {
    wirePcShell(hosts.host, bookId, (l) => goTo(l));
    if (hosts.sync) mountOfflineBanner(document.body, hosts.sync);
    pc.connect();
    void hosts.sync?.flush();
  }
  app.dataset.testid = 'reader-layout';
  app.dataset.layout = 'narrow';
  const role = pc ? await pcRole() : null;
  if (role) app.dataset.role = role;

  const view = el('div', 'reader-view');
  view.style.visibility = 'hidden';
  // available-area: what is left for the book (not under a side panel or the margin notes); reading-column: the page.
  const column = el('div', 'reading-column');
  column.className = 'reading-column';
  view.append(column);
  const area = el('div', 'available-area');
  area.className = 'reading-area';
  area.append(view);
  const prev = el('button', 'prev-page', t('controls.previousSymbol'));
  const next = el('button', 'next-page', t('controls.nextSymbol'));
  prev.ariaLabel = t('controls.previous');
  next.ariaLabel = t('controls.next');
  const progress = el('span', 'progress-text');
  document.documentElement.dataset.env = window.AndroidBridge ? 'android' : 'web';
  if (pc) document.documentElement.dataset.chrome = 'pc';
  const bar = el('div');
  bar.className = 'bar';
  const timeLeft = el('span', 'time-left');
  const slider = el('input', 'progress-slider');
  slider.type = 'range';
  slider.min = '0';
  slider.max = '1000';
  slider.value = '0';
  slider.ariaLabel = t('progress.slider');
  const info = el('div');
  info.className = 'bar-info';
  info.append(progress, timeLeft);
  const top = el('header', 'top-bar');
  top.className = 'top-bar';
  const title = el('h1', 'book-title');
  const tocButton = iconButton(el('button', 'toc-button'), ICONS.contents, t('toc.button'));
  const searchButton = iconButton(el('button', 'search-button'), ICONS.search, t('search.button'));
  const settingsButton = el('button', 'settings-button', t('settings.button'));
  // A touch screen (the phone's browser) keeps the full-width column: there is no reading width to choose.
  const readingWidth = pc && matchMedia('(pointer: fine)').matches ? createReadingWidth(app) : undefined;
  let topbar: TopBar | null = null;
  let bottomLine: HTMLElement | null = null;
  const notesOnPage = el('span', 'notes-on-page');
  let notesCount = 0;
  const drawLine = (): void => {
    if (!bottomLine) return;
    const parts: Node[] = [progress];
    if (timeLeft.textContent) parts.push(' · ', timeLeft);
    notesOnPage.textContent = t(notesCount === 1 ? 'notes.onPage.one' : 'notes.onPage.other', {
      count: notesCount,
    });
    parts.push(' · ', notesOnPage);
    bottomLine.replaceChildren(...parts);
  };
  if (pc) {
    topbar = createTopBar({ toc: tocButton, search: searchButton, settings: settingsButton });
    // Bottom bar of the PC reader (mockup browser-03): thin slider over "42% · Cap. 7 · 12 min left in chapter · 3 notes on this page".
    const center = el('div');
    center.className = 'bar-center';
    bottomLine = el('div', 'bottom-line');
    bottomLine.className = 'bottom-line';
    center.append(slider, bottomLine);
    bar.classList.add('bar-pc');
    bar.append(prev, center, next);
    app.replaceChildren(topbar.root, area, bar);
    // The docked annotations panel ends above the bottom bar, whatever its height.
    new ResizeObserver(() =>
      document.documentElement.style.setProperty('--bar-height', `${bar.offsetHeight}px`),
    ).observe(bar);
  } else {
    // Phone (and test host): own top bar (hidden in the Android WebView, the app draws it), slider and progress line.
    settingsButton.className = 'icon-btn icon-aa';
    top.append(title, tocButton, searchButton, settingsButton);
    bar.classList.add('bar-phone');
    bar.append(slider, info, prev, next);
    app.replaceChildren(top, area, bar);
  }
  const help = createShortcutHelp();
  if (topbar) topbar.help.onclick = help.toggle;

  try {
    const book = await hosts.host.getBook(bookId);
    installCsp(book.fileUrl);
    topbar?.setBook(book.title, book.author);
    title.textContent = book.title;
    notifyChrome();
    const isPdf = book.format === 'pdf';
    const reader = isPdf ? new PdfReader() : new EpubReader();
    const controller = new ReaderController(hosts.host, reader, progress);
    const bookReader = reader;
    const annotations = new AnnotationFeature({
      host: hosts.host,
      bookId: book.id,
      surface: bookReader.annotationSurface(),
      bar,
      view: column,
      noTextHint: () => book.hasText === false,
      overlay: role === 'owner' ? createOverlayFeature(book.id) : undefined,
    });
    const settings = new SettingsController(hosts.host, reader, view);
    controller.settings = settings;
    await settings.load();
    const toc = createTocPanel(reader, isPdf, () => {
      const p = reader.current()?.progress;
      return p?.kind === 'pdf' ? p.total : 1;
    });
    const search = createSearchPanel(reader);
    const settingsPanel = createSettingsPanel(settings, isPdf, {
      readingWidth,
      fit: reader instanceof PdfReader ? (mode) => reader.fit(mode) : undefined,
    });
    app.append(toc.root, search.root, settingsPanel.root);
    tocButton.onclick = toc.toggle;
    searchButton.onclick = search.toggle;
    settingsButton.onclick = settingsPanel.toggle;
    controller.shortcuts = (e, typing) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f') {
        e.preventDefault();
        search.open();
        return true;
      }
      if (typing || e.ctrlKey || e.metaKey || e.altKey) return false;
      const key = e.key.toLowerCase();
      if (/^[1-5]$/.test(key)) void annotations.highlightSelection(Number(key));
      else if (key === 'b') void annotations.toggleBookmarkHere();
      else if (key === 'n') void annotations.noteOnSelection();
      else if (key === '?') help.toggle();
      else return false;
      e.preventDefault();
      return true;
    };
    reader.onPosition((position) => {
      slider.value = String(Math.round(position.locator.progression * 1000));
      const minutes = reader.minutesLeft();
      timeLeft.textContent = minutes === null ? '' : t('time.left', { minutes });
      drawLine();
    });
    annotations.onNotesOnPage((count) => {
      notesCount = count;
      drawLine();
    });
    drawLine();
    slider.onchange = () => void controller.api().goToFraction(Number(slider.value) / 1000);
    prev.onclick = controller.prev;
    next.onclick = controller.next;
    controller.wireKeys();
    const swipe = { container: view, next: () => void controller.next(), prev: () => void controller.prev() };
    watchSwipes(document, swipe);
    reader.onDocument((doc) => watchSwipes(doc, swipe));
    const zoom = createZoom(settings, isPdf);
    watchPinch(document, view, zoom);
    reader.onDocument((doc) => watchPinch(doc, view, zoom));
    // The Android shell asks before it treats a tap as "turn page" or "show bars" (the design notes, reader hosting).
    (window as unknown as { __leggioTapIsPage?: typeof tapIsOnPage }).__leggioTapIsPage = tapIsOnPage;
    goTo = (locator) => reader.annotationSurface().jumpTo(locator);
    if (hosts.testHost || pc) {
      const w = window as unknown as { __leggio?: Record<string, unknown> };
      w.__leggio = { ...w.__leggio, reader: { ...annotations.api(), ...controller.api() } };
    }
    await controller.start(book, column);
    await annotations.start();
    const zoomButton = (id: 'in' | 'out') => {
      const label = t(id === 'in' ? 'zoom.in' : 'zoom.out');
      const b = iconButton(el('button', `zoom-${id}-button`), id === 'in' ? ICONS.add : ICONS.remove, label);
      b.ariaLabel = label;
      b.onclick = () => void zoom.step(id === 'in' ? 1 : -1);
      return b;
    };
    bar.append(zoomButton('out'), zoomButton('in'));
    notifyChrome();
    if (pc) {
      topbar?.overlaySlot.append(annotations.overlayToggles());
      const wide = matchMedia('(min-width: 1200px)');
      const room = matchMedia('(min-width: 1100px)');
      let chosen = savedView();
      // The margin column needs 620 + 48 + 320 px: below 1100 px the list takes over by itself.
      const apply = (): void => {
        const margin = chosen === 'margin' && room.matches;
        app.dataset.layout = wide.matches ? 'wide' : 'narrow';
        app.dataset.view = margin ? 'margin' : 'list';
        annotations.setDocked(wide.matches && !margin);
        annotations.setMargin(margin);
      };
      topbar?.onView((view) => {
        chosen = view;
        apply();
      });
      wide.addEventListener('change', apply);
      room.addEventListener('change', apply);
      // The notes follow the column: it changes with the window and with the reading width.
      const follow = (): void => annotations.setMargin(app.dataset.view === 'margin');
      new ResizeObserver(follow).observe(column);
      readingWidth?.onChange(follow);
      apply();
    }
    view.style.visibility = 'visible';
  } catch (error) {
    console.error(error);
    showError(app, t('error.open'));
  }
}

void boot();
