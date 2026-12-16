import { api } from '../api';
import { el } from '../dom';
import { t } from '../i18n';
import { shell } from '../shell';

/** Book details: title, author, cover, shelves (US-3.11). */
export async function renderBookDetails(root: HTMLElement): Promise<void> {
  const id = decodeURIComponent(location.hash.replace('#/books/', '').split('?')[0]);
  const [book, shelves] = await Promise.all([api.getBook(id), api.listShelves()]);
  const main = shell(root, 'library', t('details.title'));
  const back = el('a', undefined, t('details.back'));
  back.href = '#/';

  const form = el('form', undefined, undefined, 'card');
  const title = el('input', 'details-title');
  title.value = book.title;
  title.ariaLabel = t('details.titleField');
  const author = el('input', 'details-author');
  author.value = book.author;
  author.ariaLabel = t('details.authorField');
  const cover = el('img', 'details-cover', undefined, 'cover');
  cover.alt = t('library.cover', { title: book.title });
  if (book.coverUrl) cover.src = `${book.coverUrl}?v=${Date.now()}`;
  const coverInput = el('input', 'details-cover-input');
  coverInput.type = 'file';
  coverInput.accept = 'image/*';
  coverInput.ariaLabel = t('details.cover');

  const shelfBoxes = shelves.map((s) => {
    const box = el('input', `details-shelf-${s.id}`);
    box.type = 'checkbox';
    box.checked = book.shelfIds.includes(s.id);
    const label = el('label', undefined, undefined, 'row');
    label.append(box, document.createTextNode(s.name));
    return { id: s.id, box, label };
  });

  const status = el('p', 'details-status');
  status.hidden = true;
  const save = el('button', 'details-save', t('details.save'));
  save.type = 'submit';

  form.append(
    cover,
    el('label', undefined, t('details.titleField')),
    title,
    el('label', undefined, t('details.authorField')),
    author,
    el('label', undefined, t('details.cover')),
    coverInput,
    el('h2', undefined, t('details.shelves')),
    ...shelfBoxes.map((s) => s.label),
    save,
    status,
  );
  main.append(back, form);

  coverInput.onchange = () => {
    const file = coverInput.files?.[0];
    if (file) cover.src = URL.createObjectURL(file);
  };

  form.onsubmit = async (event) => {
    event.preventDefault();
    save.disabled = true;
    status.hidden = true;
    try {
      const file = coverInput.files?.[0];
      // The cover first: when the new title is visible elsewhere, the new cover is already stored.
      if (file) await api.putCover(book.id, file);
      await api.patchBook(book.id, {
        title: title.value.trim() || book.title,
        author: author.value.trim(),
        shelfIds: shelfBoxes.filter((s) => s.box.checked).map((s) => s.id),
      });
      status.textContent = t('details.saved');
    } catch {
      status.textContent = t('details.failed');
    } finally {
      status.hidden = false;
      save.disabled = false;
    }
  };
}
