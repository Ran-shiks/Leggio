import { DEFAULT_SETTINGS } from '../host/Host';
import type { Annotation, Host, ReaderSettings } from '../host/Host';
import en from '../i18n/en.json';
import { t, type MessageKey } from '../i18n';
import { ICONS, iconButton } from '../panels/dom';
import { AnnotationStore } from './AnnotationStore';
import { MarginNotes } from './MarginNotes';
import { normalizeQuote } from './normalizeQuote';
import type { OverlayFeature } from './overlay';
import type { AnnotationSurface, Box, SelectionInfo } from './types';
import './annotations.css';

function el<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  testId?: string,
  text?: string,
  className?: string,
): HTMLElementTagNameMap[K] {
  const e = document.createElement(tag);
  if (testId) e.dataset.testid = testId;
  if (text) e.textContent = text;
  if (className) e.className = className;
  return e;
}

interface MountOptions {
  host: Host;
  bookId: string;
  surface: AnnotationSurface;
  bar: HTMLElement;
  view: HTMLElement;
  /** True for a PDF whose pages carry no text. */
  noTextHint: () => boolean;
  /** Admin only: "Show notes of ..." (T4). */
  overlay?: OverlayFeature;
}

/** Highlights, notes, bookmarks and the annotations panel around one book reader. */
export class AnnotationFeature {
  private readonly store: AnnotationStore;
  private readonly surface: AnnotationSurface;
  private readonly menu = el('div', 'annotation-menu', undefined, 'lg-menu');
  private readonly editor = el('div', 'note-editor', undefined, 'lg-dialog');
  private readonly popover = el('div', 'note-popover', undefined, 'lg-dialog');
  private readonly icons = el('div', undefined, undefined, 'lg-icons');
  private readonly notice = el('div', 'annotation-notice', undefined, 'lg-notice');
  private readonly panel = el('aside', 'annotations-panel', undefined, 'lg-panel');
  private readonly list = el('div', 'annotation-list');
  private readonly margin: MarginNotes;
  private readonly toggles = el('div', undefined, undefined, 'lg-overlay-toggles');
  private readonly quoteView = el('blockquote', 'quote-view');
  private readonly bookmarkButton = el('button', 'bookmark-button', t('annotations.bookmark'));
  private readonly bookmarksButton = el('button', 'bookmarks-button', t('annotations.bookmarksList'));
  private filterBookmarksButton: HTMLButtonElement | null = null;
  private readonly filterColours = new Set<number>();
  private filterNotes = false;
  private filterBookmarks = false;
  private warned = new Set<string>();
  private settings: ReaderSettings = { ...DEFAULT_SETTINGS };
  private noticeTimer: ReturnType<typeof setTimeout> | undefined;
  private selection: SelectionInfo | null = null;
  private readonly noteButton = el('button', 'note-button', t('annotations.noteHere'));
  private readonly panelButton = el('button', 'annotations-button', t('annotations.button'));
  private readonly panelClose = el('button', undefined, t('annotations.close'));

  constructor(private readonly o: MountOptions) {
    this.surface = o.surface;
    this.store = new AnnotationStore(o.host, o.bookId);
    this.margin = new MarginNotes({
      surface: o.surface,
      view: o.view,
      list: () => this.store.list,
      colourName: (c) => this.colourName(c),
      save: (a, note) => this.saveNote(a, note),
    });
  }

  /** The "Notes by ..." toggles of the admin; the reader puts them in its top bar. */
  overlayToggles(): HTMLElement {
    return this.toggles;
  }

  private notesListener: ((count: number) => void) | null = null;

  /** Calls `listener` with the number of notes (highlights with a note) on the page shown, now and after every change. */
  onNotesOnPage(listener: (count: number) => void): void {
    this.notesListener = listener;
    this.reportNotes();
  }

  private reportNotes(): void {
    if (!this.notesListener) return;
    const n = this.store.list.filter(
      (a) => a.kind === 'highlight' && a.note && this.surface.anchorBox(a.id),
    ).length;
    this.notesListener(n);
  }

  /** Margin notes view on or off (below 1100 px the reader shows the list instead). */
  setMargin(on: boolean): void {
    this.margin.setActive(on);
    this.refreshChrome();
  }

  private async saveNote(a: Annotation, note: string | null): Promise<void> {
    const latest = this.store.list.find((x) => x.id === a.id) ?? a;
    await this.store.upsert({ ...latest, note });
  }

  async start(): Promise<void> {
    const { o } = this;
    for (const e of [this.menu, this.editor, this.popover, this.panel, this.notice]) e.hidden = true;
    const button = this.panelButton;
    button.onclick = () => {
      this.panel.hidden = !this.panel.hidden;
      if (!this.panel.hidden) this.renderPanel();
    };
    iconButton(this.bookmarkButton, ICONS.bookmark, t('annotations.bookmark'));
    iconButton(button, ICONS.annotations, t('annotations.button'));
    iconButton(this.panelClose, ICONS.close, t('annotations.close'));
    this.bookmarkButton.ariaPressed = 'false';
    this.bookmarkButton.onclick = () => void this.toggleBookmark();
    iconButton(this.noteButton, ICONS.note, t('annotations.noteHere'));
    // Pressing the button must not clear the text selection it acts on.
    this.noteButton.onpointerdown = (e) => e.preventDefault();
    this.noteButton.onmousedown = (e) => e.preventDefault();
    this.noteButton.onclick = () => void this.noteFromBar();
    iconButton(this.bookmarksButton, ICONS.bookmarks, t('annotations.bookmarksList'));
    this.bookmarksButton.onclick = () => this.showBookmarks();
    o.bar.append(this.bookmarkButton, this.bookmarksButton, this.noteButton, button);
    this.buildPanel();
    document.body.append(this.menu, this.editor, this.popover, this.icons, this.notice, this.panel);

    this.surface.onSelection((s) => {
      this.selection = s;
      if (s) this.showNewMenu(s);
      else this.hideMenu();
    });
    this.surface.onHighlightTap((id, box) => this.showExistingMenu(id, box));
    this.surface.onRelayout(() => {
      this.refreshChrome();
      void this.refreshWarnings();
    });
    document.addEventListener('pointerdown', (e) => {
      const target = e.target as Node;
      if (!this.menu.contains(target)) this.hideMenu();
      if (!this.popover.contains(target) && !this.icons.contains(target)) this.popover.hidden = true;
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') {
        this.hideMenu();
        this.popover.hidden = true;
        this.editor.hidden = true;
      }
    });
    this.watchNoText();

    this.settings = (await o.host.getSettings()) ?? { ...DEFAULT_SETTINGS };
    this.store.onChange(() => {
      this.surface.setHighlights(this.store.list, this.store.colours);
      this.refreshChrome();
      if (!this.panel.hidden) this.renderPanel();
      void this.refreshWarnings();
    });
    o.host.subscribe?.((event) => {
      if (event.name === 'annotation.changed') {
        const a = event.payload as Annotation;
        if (!a.readOnly) this.store.receive(a);
        else if (o.overlay?.onGuestAnnotation(a)) this.store.receive(a);
      } else if (event.name === 'annotation.deleted') {
        const p = event.payload as { id: string; bookId: string };
        this.store.drop(p.id, p.bookId);
      }
    });
    await this.store.load();
    if (o.overlay) await this.startOverlay(o.overlay);
  }

  private async startOverlay(overlay: OverlayFeature): Promise<void> {
    overlay.onChange(() => {
      this.renderToggles(overlay);
      void this.store.load();
    });
    await overlay.load();
    this.renderToggles(overlay);
  }

  /** One "Show notes of <guest>" button per guest who can see the book (admin only). */
  private renderToggles(overlay: OverlayFeature): void {
    const guests = overlay.guests();
    if (!guests.length) {
      this.toggles.replaceChildren();
      return;
    }
    this.toggles.replaceChildren(
      ...guests.map((g) => {
        const b = el('button', `overlay-toggle-${g.profileId}`, t('overlay.show', { name: g.name }));
        b.ariaPressed = String(g.shown);
        b.onclick = () => void overlay.setShown(g.profileId, !overlay.isShown(g.profileId));
        return b;
      }),
    );
  }

  /** Wide layout: the panel stays open beside the text, with no button to open or close it. */
  setDocked(on: boolean): void {
    this.panel.dataset.docked = String(on);
    this.panelClose.hidden = on;
    this.panel.hidden = !on;
    if (on) this.renderPanel();
  }

  // --- keyboard shortcuts (US-3.09) ---

  /** `1`..`5`: highlight the current selection with that colour. */
  async highlightSelection(colour: number): Promise<void> {
    const sel = this.selection;
    if (!sel) return;
    this.selection = null;
    this.hideMenu();
    await this.store.create({
      kind: 'highlight',
      color: colour,
      locator: sel.locator,
      quote: sel.quote,
      note: null,
    });
    sel.clear();
  }

  /** `n`: highlight the selection (colour 1) and open its note editor. */
  async noteOnSelection(): Promise<void> {
    const sel = this.selection;
    if (!sel) return;
    this.selection = null;
    this.hideMenu();
    const created = await this.store.create({
      kind: 'highlight',
      color: 1,
      locator: sel.locator,
      quote: sel.quote,
      note: null,
    });
    sel.clear();
    this.openEditor(created);
  }

  /** The bar's note button: edit a note on the selection, or say what to do first. */
  private async noteFromBar(): Promise<void> {
    if (!this.selection) return this.showNotice(t('annotations.selectFirst'), 4000);
    await this.noteOnSelection();
  }

  private showNotice(text: string, ms: number): void {
    this.notice.textContent = text;
    this.notice.hidden = false;
    clearTimeout(this.noticeTimer);
    this.noticeTimer = setTimeout(() => (this.notice.hidden = true), ms);
  }

  /** `b`: bookmark or un-bookmark the page shown. */
  toggleBookmarkHere(): Promise<void> {
    return this.toggleBookmark();
  }

  /** Test and shell hooks (the design notes). */
  api() {
    return {
      highlights: () => this.surface.highlights(),
    };
  }

  // --- selection menu ---

  /** The name of a colour: the person's own, or the default in the language of the page (the server answers English). */
  private colourName = (c: number): string => {
    const name = this.store.colours[c];
    const key = `colour.default.${c}` as MessageKey;
    if (!name) return t(key);
    return name === en[key] ? t(key) : name;
  };

  private placeMenu(box: Box): void {
    this.menu.hidden = false;
    const w = this.menu.offsetWidth;
    const h = this.menu.offsetHeight;
    const left = Math.min(Math.max(8, box.left), Math.max(8, window.innerWidth - w - 8));
    let top = box.bottom + 10;
    if (top + h > window.innerHeight - 8) top = Math.max(8, box.top - h - 10);
    this.menu.style.left = `${left}px`;
    this.menu.style.top = `${top}px`;
  }

  private hideMenu(): void {
    this.menu.hidden = true;
  }

  private fillMenu(mode: 'new' | 'existing', current: number | null, actions: MenuActions): void {
    this.menu.dataset.mode = mode;
    const row = el('div', undefined, undefined, 'lg-colours');
    for (let c = 1; c <= 5; c++) {
      const b = el('button', `colour-${c}`);
      b.dataset.colour = String(c);
      b.append(el('span', undefined, undefined, 'lg-dot'), document.createTextNode(this.colourName(c)));
      b.ariaPressed = String(current === c);
      b.onclick = () => void actions.colour(c);
      row.append(b);
    }
    const note = iconButton(
      el('button'),
      ICONS.note,
      actions.hasNote ? t('annotations.editNote') : t('annotations.addNote'),
    );
    note.onclick = () => void actions.note();
    const buttons: HTMLElement[] = [row, note];
    if (actions.copy) {
      const copy = iconButton(el('button', 'copy-button'), ICONS.copy, t('annotations.copy'));
      copy.onclick = () => void actions.copy!();
      buttons.push(copy);
    }
    if (actions.remove) {
      const del = el('button', undefined, t('annotations.delete'));
      del.onclick = () => void actions.remove!();
      buttons.push(del);
    }
    this.menu.replaceChildren(...buttons);
  }

  private showNewMenu(sel: SelectionInfo): void {
    const create = async (colour: number) => {
      this.hideMenu();
      const a = await this.store.create({
        kind: 'highlight',
        color: colour,
        locator: sel.locator,
        quote: sel.quote,
        note: null,
      });
      sel.clear();
      return a;
    };
    this.fillMenu('new', null, {
      hasNote: false,
      copy: async () => {
        this.hideMenu();
        await navigator.clipboard?.writeText(sel.quote).catch(() => undefined);
      },
      colour: async (c) => void (await create(c)),
      note: async () => this.openEditor(await create(1)),
    });
    this.placeMenu(sel.box);
  }

  private showExistingMenu(id: string, box: Box): void {
    const a = this.store.list.find((x) => x.id === id);
    if (!a) return;
    if (a.readOnly) {
      this.menu.dataset.mode = 'readonly';
      this.menu.replaceChildren(
        el('div', 'readonly-owner', a.profileName ?? ''),
        el('div', 'readonly-note', a.note || t('overlay.noNote')),
      );
      this.placeMenu(box);
      return;
    }
    this.fillMenu('existing', a.color, {
      hasNote: !!a.note,
      colour: async (c) => {
        this.hideMenu();
        await this.store.upsert({ ...a, color: c });
      },
      note: () => {
        this.hideMenu();
        this.openEditor(a);
      },
      remove: async () => {
        this.hideMenu();
        await this.store.remove(a.id);
      },
    });
    this.placeMenu(box);
  }

  // --- notes ---

  private openEditor(a: Annotation): void {
    if (this.margin.edit(a.id)) return;
    const input = el('textarea', 'note-input');
    input.value = a.note ?? '';
    const save = el('button', 'note-save', t('annotations.noteSave'));
    const del = el('button', 'note-delete', t('annotations.noteDelete'));
    const cancel = el('button', undefined, t('annotations.noteCancel'));
    const latest = () => this.store.list.find((x) => x.id === a.id) ?? a;
    save.onclick = async () => {
      this.editor.hidden = true;
      await this.store.upsert({ ...latest(), note: input.value.trim() || null });
    };
    del.onclick = async () => {
      this.editor.hidden = true;
      await this.store.upsert({ ...latest(), note: null });
    };
    cancel.onclick = () => (this.editor.hidden = true);
    this.editor.replaceChildren(input, save, del, cancel);
    this.editor.hidden = false;
    input.focus();
  }

  private openPopover(a: Annotation, anchor: HTMLElement): void {
    const text = el('p', 'note-text', a.note ?? '');
    const edit = el('button', 'note-edit', t('annotations.noteEdit'));
    edit.onclick = () => {
      this.popover.hidden = true;
      this.openEditor(a);
    };
    this.popover.replaceChildren(...(a.readOnly ? [text] : [text, edit]));
    const r = anchor.getBoundingClientRect();
    this.popover.hidden = false;
    this.popover.style.top = `${Math.max(8, r.top)}px`;
    this.popover.style.left = `${Math.max(8, r.left - this.popover.offsetWidth - 8)}px`;
  }

  /** Margin icons and the bookmark state: everything that depends on what the page shows. */
  private refreshChrome(): void {
    const view = this.o.view.getBoundingClientRect();
    const icons: HTMLElement[] = [];
    for (const a of this.store.list) {
      if (a.kind !== 'highlight' || !a.note) continue;
      const box = this.surface.anchorBox(a.id);
      if (!box) continue;
      const icon = el('button', `note-icon-${a.id}`, '✎', 'lg-note-icon');
      icon.ariaLabel = t('annotations.noteIcon');
      icon.style.left = `${view.right - 32}px`;
      icon.style.top = `${box.top}px`;
      icon.onclick = () => this.openPopover(this.store.list.find((x) => x.id === a.id) ?? a, icon);
      icons.push(icon);
    }
    this.icons.replaceChildren(...(this.margin.isActive() ? [] : icons));
    this.margin.render();
    this.reportNotes();
    this.showBookmarkState(this.bookmarksHere().length > 0);
  }

  private showBookmarkState(on: boolean): void {
    this.bookmarkButton.ariaPressed = String(on);
    iconButton(this.bookmarkButton, on ? ICONS.bookmarkFilled : ICONS.bookmark, t('annotations.bookmark'));
  }

  // --- bookmarks ---

  private bookmarksHere(): Annotation[] {
    return this.store.list.filter(
      (a) => !a.readOnly && a.kind === 'bookmark' && this.surface.isOnPage(a.locator),
    );
  }

  private async toggleBookmark(): Promise<void> {
    const here = this.bookmarksHere();
    if (here.length) {
      for (const a of here) await this.store.remove(a.id);
      this.showNotice(t('annotations.bookmarkRemoved'), 2500);
      return;
    }
    const locator = this.surface.currentPosition();
    if (!locator) return;
    await this.store.create({ kind: 'bookmark', color: null, locator, quote: null, note: null });
    this.showNotice(t('annotations.bookmarkAdded'), 2500);
  }

  // --- PDF without text ---

  private watchNoText(): void {
    let down: { x: number; y: number } | null = null;
    this.o.view.addEventListener('pointerdown', (e) => (down = { x: e.clientX, y: e.clientY }));
    this.o.view.addEventListener('pointerup', (e) => {
      if (!down || (this.surface.textAvailable() && !this.o.noTextHint())) return;
      if (Math.hypot(e.clientX - down.x, e.clientY - down.y) < 5) return;
      this.showNotice(t('annotations.noText'), 8000);
    });
  }

  // --- the panel ---

  /** The bookmarks button of the bar: the panel, filtered to bookmarks. */
  private showBookmarks(): void {
    this.filterBookmarks = true;
    if (this.filterBookmarksButton) this.filterBookmarksButton.ariaPressed = 'true';
    this.panel.hidden = false;
    this.renderPanel();
  }

  private buildPanel(): void {
    const grip = el('button', undefined, undefined, 'sheet-grip');
    grip.ariaLabel = t('annotations.expand');
    grip.onclick = () => (this.panel.dataset.expanded = String(this.panel.dataset.expanded !== 'true'));
    const head = el('div', undefined, undefined, 'lg-panel-head');
    const close = this.panelClose;
    close.onclick = () => (this.panel.hidden = true);
    const filters = el('div', undefined, undefined, 'lg-filters');
    const toggle = (b: HTMLButtonElement, on: () => boolean, flip: () => void) => {
      b.ariaPressed = 'false';
      b.onclick = () => {
        flip();
        b.ariaPressed = String(on());
        this.renderPanel();
      };
      filters.append(b);
    };
    for (let c = 1; c <= 5; c++) {
      const b = el('button', `filter-colour-${c}`, this.colourName(c));
      toggle(
        b,
        () => this.filterColours.has(c),
        () => (this.filterColours.has(c) ? this.filterColours.delete(c) : this.filterColours.add(c)),
      );
      this.store.onChange(() => (b.textContent = this.colourName(c)));
    }
    toggle(
      el('button', 'filter-notes', t('annotations.filterNotes')),
      () => this.filterNotes,
      () => (this.filterNotes = !this.filterNotes),
    );
    this.filterBookmarksButton = el('button', 'filter-bookmarks', t('annotations.filterBookmarks'));
    toggle(
      this.filterBookmarksButton,
      () => this.filterBookmarks,
      () => (this.filterBookmarks = !this.filterBookmarks),
    );
    this.quoteView.hidden = true;
    head.append(el('strong', undefined, t('annotations.title')), close);
    // PC: the toggles live in the top bar (main.ts moves them); on the phone they stay in the panel.
    this.panel.append(grip, head, this.toggles, filters, this.list, this.quoteView);
  }

  private sorted(): Annotation[] {
    const key = (a: Annotation) => a.locator.progression + (a.locator.pdf?.start ?? 0) * 1e-9;
    return [...this.store.list].sort((a, b) => key(a) - key(b) || a.createdAt - b.createdAt);
  }

  private matchesFilter(a: Annotation): boolean {
    if (!this.filterColours.size && !this.filterNotes && !this.filterBookmarks) return true;
    return (
      (a.kind === 'highlight' && a.color !== null && this.filterColours.has(a.color)) ||
      (this.filterNotes && !!a.note) ||
      (this.filterBookmarks && a.kind === 'bookmark')
    );
  }

  private titleOf(a: Annotation): string {
    if (a.kind === 'highlight') return normalizeQuote(a.quote ?? a.locator.quote?.exact ?? '');
    return a.locator.pdf
      ? t('annotations.bookmarkPdf', { page: a.locator.pdf.page })
      : t('annotations.bookmarkEpub', { percent: Math.round(a.locator.progression * 100) });
  }

  private renderPanel(): void {
    const shown = this.sorted().filter((a) => this.matchesFilter(a));
    const entries = shown.filter((a) => !a.readOnly).map((a) => this.entryRow(a));
    const groups = new Map<string, Annotation[]>();
    for (const a of shown.filter((x) => x.readOnly))
      groups.set(a.profileId ?? '', [...(groups.get(a.profileId ?? '') ?? []), a]);
    const sections = [...groups].map(([profileId, items]) => {
      const group = el('section', `annotations-group-${profileId}`, undefined, 'lg-group');
      group.append(el('h3', undefined, items[0].profileName ?? ''), ...items.map((a) => this.entryRow(a)));
      return group;
    });
    this.list.replaceChildren(...entries, ...sections);
    if (!entries.length && !sections.length) this.list.append(el('p', undefined, t('annotations.empty')));
  }

  private entryRow(a: Annotation): HTMLElement {
    const row = el('div', 'annotation-entry', undefined, 'lg-entry');
    row.dataset.kind = a.kind;
    row.dataset.annotationId = a.id;
    if (a.readOnly) {
      row.dataset.readonly = 'true';
      row.dataset.owner = a.profileId ?? '';
    }
    row.tabIndex = 0;
    const meta = el('div', 'entry-meta');
    const dot = el('span', 'entry-dot');
    if (a.kind === 'highlight') dot.style.background = `var(--highlight-${a.color ?? 1})`;
    meta.append(dot);
    const parts: HTMLElement[] = [];
    if (a.kind === 'highlight' && a.color) parts.push(el('span', 'entry-colour', this.colourName(a.color)));
    else if (a.kind === 'bookmark') parts.push(el('span', 'entry-kind', t('annotations.bookmarkKind')));
    const chapter =
      a.locator.chapter ?? (a.locator.pdf ? t('annotations.pdfPage', { page: a.locator.pdf.page }) : '');
    if (chapter) parts.push(el('span', 'entry-chapter', chapter));
    if (!a.locator.pdf)
      parts.push(el('span', 'entry-percent', `${Math.round(a.locator.progression * 100)}%`));
    if (a.readOnly) parts.push(el('span', 'entry-owner', a.profileName ?? ''));
    parts.forEach((p, i) => meta.append(...(i ? [' · ', p] : [p])));
    row.append(meta, el('div', 'entry-title', this.titleOf(a)));
    if (a.note) row.append(el('div', 'entry-note', a.note));
    if (this.warned.has(a.id)) row.append(el('div', 'entry-warning', t('annotations.notFound')));
    row.onclick = () => void this.openEntry(a);
    return row;
  }

  private async openEntry(a: Annotation): Promise<void> {
    if (a.kind === 'bookmark') {
      this.quoteView.hidden = true;
      this.panel.hidden = true;
      return this.surface.jumpTo(a.locator);
    }
    const found = await this.surface.resolve(a);
    if (!found) {
      this.quoteView.textContent = this.titleOf(a);
      this.quoteView.hidden = false;
      return;
    }
    this.quoteView.hidden = true;
    this.panel.hidden = true;
    await this.surface.jumpTo(found);
  }

  /** Highlights whose text cannot be found get the warning; settled asynchronously (chapters load on demand). */
  private async refreshWarnings(): Promise<void> {
    const highlights = this.store.list.filter((a) => a.kind === 'highlight');
    const results = await Promise.all(
      highlights.map(async (a) => [a.id, await this.surface.resolve(a)] as const),
    );
    const next = new Set(results.filter(([, loc]) => !loc).map(([id]) => id));
    if (next.size === this.warned.size && [...next].every((id) => this.warned.has(id))) return;
    this.warned = next;
    if (!this.panel.hidden) this.renderPanel();
  }
}

interface MenuActions {
  hasNote: boolean;
  copy?(): void | Promise<void>;
  colour(c: number): void | Promise<void>;
  note(): void | Promise<void>;
  remove?(): void | Promise<void>;
}
