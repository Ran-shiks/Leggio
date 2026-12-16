import { icon } from '../../../shared/components/icons';
import type { Annotation } from '../host/Host';
import { t } from '../i18n';
import { colourOf, type AnnotationSurface } from './types';

/** Space between two cards, and between a card and the column edge, in px. */
const GAP = 8;
/** Height from the top of a card to its first line: the connector meets the card there. */
const LINE_OFFSET = 16;

export interface MarginDeps {
  surface: AnnotationSurface;
  view: HTMLElement;
  list(): Annotation[];
  colourName(colour: number): string;
  /** Saves the note of an annotation; null removes it. */
  save(annotation: Annotation, note: string | null): Promise<void>;
}

function el<K extends keyof HTMLElementTagNameMap>(tag: K, className?: string, text?: string) {
  const e = document.createElement(tag);
  if (className) e.className = className;
  if (text) e.textContent = text;
  return e;
}

/**
 * The "Margin notes" view of the PC reader: every highlight with a note gets a card in a column beside the text,
 * level with the highlight and joined to it by a line in the highlight colour. Cards that would overlap are pushed
 * down. The note being written is a card with a primary border, and its highlight is outlined in the text.
 */
export class MarginNotes {
  readonly root = el('div', 'margin-notes');
  private active = false;
  private editing: string | null = null;
  private readonly cards = new Map<string, { key: string; card: HTMLElement; line: HTMLElement }>();

  constructor(private readonly d: MarginDeps) {
    this.root.dataset.testid = 'margin-notes-column';
    this.root.hidden = true;
    document.body.append(this.root);
  }

  isActive(): boolean {
    return this.active;
  }

  setActive(on: boolean): void {
    this.active = on;
    this.root.hidden = !on;
    document.documentElement.dataset.readerView = on ? 'margin' : 'list';
    if (!on) this.d.surface.outline(null);
    this.render();
  }

  /** Starts writing the note of `id`; false when the margin is not shown (the caller opens its dialog). */
  edit(id: string): boolean {
    if (!this.active) return false;
    this.editing = id;
    this.render();
    return true;
  }

  private stop(): void {
    this.editing = null;
    this.render();
  }

  render(): void {
    if (!this.active) return;
    const view = this.d.view.getBoundingClientRect();
    Object.assign(this.root.style, {
      left: `${view.right + 48}px`,
      top: `${view.top}px`,
      height: `${view.height}px`,
    });
    const shown: { a: Annotation; anchor: number }[] = [];
    for (const a of this.d.list()) {
      if (a.kind !== 'highlight' || (!a.note && a.id !== this.editing)) continue;
      const box = this.d.surface.anchorBox(a.id);
      if (box) shown.push({ a, anchor: (box.top + box.bottom) / 2 - view.top });
    }
    shown.sort((x, y) => x.anchor - y.anchor);
    const keep = new Set<string>();
    let floor = 0;
    for (const { a, anchor } of shown) {
      keep.add(a.id);
      const entry = this.entryFor(a);
      if (!entry.card.isConnected) this.root.append(entry.card, entry.line);
      const top = Math.max(anchor - LINE_OFFSET, floor);
      entry.card.style.top = `${top}px`;
      floor = top + entry.card.offsetHeight + GAP;
      // The line leaves the text at the highlight height and meets the card, bending down when the card was pushed.
      const target = top + LINE_OFFSET;
      entry.line.style.top = `${Math.min(anchor, target)}px`;
      entry.line.style.height = `${Math.abs(target - anchor) + 2}px`;
    }
    for (const [id, entry] of this.cards)
      if (!keep.has(id)) {
        entry.card.remove();
        entry.line.remove();
        this.cards.delete(id);
      }
    this.d.surface.outline(this.editing && keep.has(this.editing) ? this.editing : null);
  }

  private entryFor(a: Annotation): { key: string; card: HTMLElement; line: HTMLElement } {
    const key = `${a.updatedAt}|${a.note ?? ''}|${a.color}|${a.readOnly}|${this.editing === a.id}`;
    const old = this.cards.get(a.id);
    if (old && old.key === key) return old;
    old?.card.remove();
    old?.line.remove();
    const line = el('div', 'margin-line');
    line.style.setProperty('--note-colour', colourOf(a.color ?? 1));
    line.dataset.readonly = String(!!a.readOnly);
    const card = this.buildCard(a);
    const entry = { key, card, line };
    this.cards.set(a.id, entry);
    return entry;
  }

  private heading(a: Annotation): HTMLElement {
    const head = el('div', 'margin-head');
    const dot = el('span', 'margin-dot');
    dot.style.setProperty('--note-colour', colourOf(a.color ?? 1));
    const colour = this.d.colourName(a.color ?? 1);
    head.append(dot, el('span', 'margin-name', a.readOnly ? `${a.profileName ?? ''} · ${colour}` : colour));
    if (a.readOnly) {
      const lock = el('span', 'margin-lock');
      lock.append(icon('lock'), el('span', undefined, t('margin.readOnly')));
      head.append(lock);
    }
    return head;
  }

  private buildCard(a: Annotation): HTMLElement {
    const card = el('article', 'margin-card');
    card.dataset.testid = `margin-note-${a.id}`;
    card.dataset.owner = a.readOnly ? 'guest' : 'own';
    card.append(this.heading(a));
    if (a.readOnly) {
      card.dataset.readonly = 'true';
      card.append(el('p', 'margin-text', a.note ?? ''));
    } else if (this.editing === a.id) this.fillEditor(card, a);
    else this.fillOwn(card, a);
    return card;
  }

  private fillOwn(card: HTMLElement, a: Annotation): void {
    card.append(el('p', 'margin-text', a.note ?? ''));
    const actions = el('div', 'margin-actions');
    const edit = el('button');
    edit.dataset.testid = `margin-edit-${a.id}`;
    edit.ariaLabel = t('annotations.noteEdit');
    edit.append(icon('edit'));
    edit.onclick = () => this.edit(a.id);
    const del = el('button');
    del.dataset.testid = `margin-delete-${a.id}`;
    del.ariaLabel = t('annotations.noteDelete');
    del.append(icon('delete'));
    del.onclick = () => void this.d.save(a, null);
    actions.append(edit, del);
    card.append(actions);
  }

  private fillEditor(card: HTMLElement, a: Annotation): void {
    card.dataset.editing = 'true';
    const input = el('textarea');
    input.dataset.testid = 'note-input';
    input.value = a.note ?? '';
    input.ariaLabel = t('annotations.addNote');
    const save = el('button', 'primary', t('annotations.noteSave'));
    save.dataset.testid = 'note-save';
    const cancel = el('button', 'text', t('annotations.noteCancel'));
    const commit = async (): Promise<void> => {
      this.editing = null;
      await this.d.save(a, input.value.trim() || null);
      this.render();
    };
    save.onclick = () => void commit();
    cancel.onclick = () => this.stop();
    input.onkeydown = (e) => {
      if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) {
        e.preventDefault();
        void commit();
      } else if (e.key === 'Escape') {
        e.preventDefault();
        this.stop();
      }
    };
    const actions = el('div', 'margin-buttons');
    if (a.note) {
      const del = el('button', 'text', t('annotations.noteDelete'));
      del.dataset.testid = 'note-delete';
      del.onclick = async () => {
        this.editing = null;
        await this.d.save(a, null);
        this.render();
      };
      actions.append(del);
    }
    actions.append(cancel, save);
    card.append(input, el('p', 'margin-hint', t('margin.hint')), actions);
    setTimeout(() => input.focus(), 0);
  }
}
