import { api, ApiError, type ShelfDto } from '../api';
import { el } from '../dom';
import { t } from '../i18n';

/** What to tell the person about one uploaded file. */
async function uploadOne(
  file: File,
  shelfId: string | null,
  limitMb: () => Promise<number>,
): Promise<string> {
  try {
    const book = await api.upload(file, shelfId);
    return t('library.upload.added', { title: book.title });
  } catch (e) {
    if (!(e instanceof ApiError)) return t('library.upload.failed', { name: file.name });
    if (e.code === 'duplicate') {
      return t('library.upload.duplicate', { title: e.body?.existingTitle ?? file.name });
    }
    if (e.code === 'unsupported_format') return t('library.upload.unsupported', { name: file.name });
    if (e.code === 'too_large') {
      return t('library.upload.tooLarge', { limit: await limitMb(), name: file.name });
    }
    return t('library.upload.failed', { name: file.name });
  }
}

export interface Upload {
  root: HTMLElement;
  setShelves(shelves: ShelfDto[]): void;
  /** Opens the file chooser (the "Upload" button). */
  pick(): void;
  /** Removes the full-page drop overlay when the library page is left. */
  dispose(): void;
}

/** Drop zone with the shelf chooser; `onDone` runs after every batch so the grid can refresh. */
export function createUpload(onDone: () => void, shelfRequired = false): Upload {
  const root = el('section', undefined, undefined, 'upload');
  // The strip stays in the DOM (tests and the drop handlers drive it) but is visually hidden.
  const strip = el('div', undefined, undefined, 'upload-strip');
  const zone = el('div', 'upload-dropzone', undefined, 'dropzone');
  const input = el('input', 'upload-input');
  input.type = 'file';
  input.multiple = true;
  input.accept = '.epub,.pdf,application/epub+zip,application/pdf';
  zone.append(el('p', undefined, t('library.upload.drop')), input);

  const shelf = el('select', 'upload-shelf');
  shelf.ariaLabel = t('library.upload.shelf');
  const message = el('div', 'upload-message', undefined, 'upload-message');
  message.hidden = true;
  strip.append(zone, el('label', undefined, t('library.upload.shelf')), shelf);
  root.append(strip, message);

  // The Upload button: pick the shelf, then the files.
  const dialog = el('div', 'upload-dialog', undefined, 'upload-dialog');
  dialog.hidden = true;
  const dialogShelf = el('select', 'upload-dialog-shelf');
  dialogShelf.ariaLabel = t('library.upload.shelf');
  const dialogLabel = el('label', undefined, t('library.upload.shelf'));
  dialogLabel.append(dialogShelf);
  const choose = el('button', 'upload-dialog-choose', t('library.upload.choose'), 'primary');
  const cancel = el('button', 'upload-dialog-cancel', t('library.upload.cancel'), 'text');
  const actions = el('div', undefined, undefined, 'upload-dialog-actions');
  actions.append(cancel, choose);
  const card = el('div', undefined, undefined, 'upload-dialog-card');
  card.append(el('h2', undefined, t('library.upload.button')), dialogLabel, actions);
  dialog.append(card);
  root.append(dialog);
  cancel.onclick = () => (dialog.hidden = true);
  dialog.onclick = (e) => {
    if (e.target === dialog) dialog.hidden = true;
  };
  choose.onclick = () => {
    shelf.value = dialogShelf.value;
    dialog.hidden = true;
    input.click();
  };

  const limit = async (): Promise<number> => (await api.getServerSettings()).maxUploadMb;

  async function send(files: File[]): Promise<void> {
    if (!files.length) return;
    message.hidden = false;
    message.replaceChildren();
    const chosen = shelf.value || null;
    for (const file of files) {
      const line = el('p');
      message.append(line);
      line.textContent = await uploadOne(file, chosen, limit);
      onDone();
    }
  }

  // Full-page overlay: files dragged anywhere over the page, with the same shelf choice.
  const overlay = el('div', 'drop-overlay', undefined, 'drop-overlay');
  overlay.hidden = true;
  const overlayShelf = el('select', 'drop-shelf');
  overlayShelf.ariaLabel = t('library.upload.shelf');
  const overlayLabel = el('label', undefined, t('library.upload.shelf'));
  overlayLabel.append(overlayShelf);
  overlay.append(el('span', undefined, t('library.upload.overlay')), overlayLabel);
  document.body.append(overlay);
  let depth = 0;
  const hasFiles = (e: DragEvent): boolean => !!e.dataTransfer && [...e.dataTransfer.types].includes('Files');
  const hide = (): void => {
    depth = 0;
    overlay.hidden = true;
  };
  const onEnter = (e: DragEvent): void => {
    if (!hasFiles(e)) return;
    depth++;
    overlay.hidden = false;
    overlayShelf.value = shelf.value;
  };
  const onLeave = (e: DragEvent): void => {
    if (hasFiles(e) && --depth <= 0) hide();
  };
  const onOver = (e: DragEvent): void => {
    if (hasFiles(e)) e.preventDefault();
  };
  const onDrop = (e: DragEvent): void => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    if (!overlay.hidden) {
      shelf.value = overlayShelf.value;
      void send([...(e.dataTransfer?.files ?? [])]);
    }
    hide();
  };
  window.addEventListener('dragenter', onEnter);
  window.addEventListener('dragleave', onLeave);
  window.addEventListener('dragover', onOver);
  window.addEventListener('drop', onDrop);

  zone.addEventListener('dragenter', (e) => {
    e.preventDefault();
    zone.classList.add('over');
  });
  zone.addEventListener('dragover', (e) => e.preventDefault());
  zone.addEventListener('dragleave', () => zone.classList.remove('over'));
  zone.addEventListener('drop', (e) => {
    e.preventDefault();
    zone.classList.remove('over');
    e.stopPropagation();
    hide();
    void send([...(e.dataTransfer?.files ?? [])]);
  });
  input.onchange = () => {
    void send([...(input.files ?? [])]);
    input.value = '';
  };
  zone.onclick = (e) => {
    if (e.target !== input) input.click();
  };

  return {
    root,
    pick() {
      dialogShelf.replaceChildren(...[...shelf.options].map((o) => o.cloneNode(true)));
      dialogShelf.value = shelf.value;
      dialog.hidden = false;
      choose.focus();
    },
    dispose() {
      window.removeEventListener('dragenter', onEnter);
      window.removeEventListener('dragleave', onLeave);
      window.removeEventListener('dragover', onOver);
      window.removeEventListener('drop', onDrop);
      overlay.remove();
    },
    setShelves(shelves) {
      const current = shelf.value;
      const none = el('option', undefined, t('library.upload.noShelf'));
      none.value = '';
      const options = shelves.map((s) => Object.assign(el('option', undefined, s.name), { value: s.id }));
      // A guest sees a book only on a shelf shared with him, so he must pick one.
      shelf.replaceChildren(...(shelfRequired ? [] : [none]), ...options);
      overlayShelf.replaceChildren(...[...shelf.options].map((o) => o.cloneNode(true)));
      shelf.value = shelves.some((s) => s.id === current)
        ? current
        : shelfRequired
          ? (shelves[0]?.id ?? '')
          : '';
    },
  };
}
