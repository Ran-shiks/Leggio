import { api, ApiError, type ShelfDto } from '../api';
import { el } from '../dom';
import { onEvent } from '../events';
import { t } from '../i18n';
import { shell } from '../shell';

/** Create, rename, delete shelves (US-3.11). Deleting a shelf never deletes its books. */
export async function renderShelves(root: HTMLElement): Promise<() => void> {
  const main = shell(root, 'shelves', t('shelves.title'));
  const form = el('form', undefined, undefined, 'row');
  const name = el('input', 'shelf-new-name');
  name.placeholder = t('shelves.new');
  name.ariaLabel = t('shelves.new');
  const create = el('button', 'shelf-create', t('shelves.create'));
  create.type = 'submit';
  const error = el('p', 'shelf-error', undefined, 'error');
  error.hidden = true;
  const list = el('div', 'shelf-list');
  form.append(name, create);
  main.append(form, error, list);

  const fail = (e: unknown): void => {
    error.textContent =
      e instanceof ApiError && e.code === 'shelf_exists' ? t('shelves.exists') : t('error.load');
    error.hidden = false;
  };

  function row(shelf: ShelfDto): HTMLElement {
    const r = el('div', `shelf-row-${shelf.id}`, undefined, 'row');
    const input = el('input', 'shelf-rename-input');
    input.value = shelf.name;
    input.ariaLabel = t('shelves.rename');
    const save = el('button', 'shelf-rename-save', t('shelves.rename'));
    const del = el('button', 'shelf-delete', t('shelves.delete'));
    save.onclick = async () => {
      error.hidden = true;
      const next = input.value.trim();
      if (!next || next === shelf.name) return;
      try {
        await api.renameShelf(shelf.id, next);
        await refresh();
      } catch (e) {
        fail(e);
      }
    };
    del.onclick = async () => {
      if (!confirm(t('shelves.deleteConfirm', { name: shelf.name }))) return;
      try {
        await api.deleteShelf(shelf.id);
        await refresh();
      } catch (e) {
        fail(e);
      }
    };
    r.append(
      el('strong', 'shelf-name', shelf.name),
      el('span', undefined, t('shelves.count', { count: shelf.bookCount })),
      input,
      save,
      del,
    );
    return r;
  }

  async function refresh(): Promise<void> {
    const shelves = await api.listShelves();
    list.replaceChildren(...(shelves.length ? shelves.map(row) : [el('p', undefined, t('shelves.empty'))]));
  }

  form.onsubmit = async (event) => {
    event.preventDefault();
    error.hidden = true;
    const value = name.value.trim();
    if (!value) return;
    try {
      await api.createShelf(value);
      name.value = '';
      await refresh();
    } catch (e) {
      fail(e);
    }
  };

  await refresh();
  return onEvent((event) => {
    if (event.name === 'library.changed' && !root.contains(document.activeElement as Node | null))
      void refresh();
  });
}
