import { api, type BookDto } from '../api';
import { el } from '../dom';
import { t } from '../i18n';

/**
 * Delete confirmation with the same texts as the phone (US-3.11). The impact line and the export button
 * appear only when the book has highlights or notes. Resolves true after the book was deleted.
 */
export async function confirmDelete(book: BookDto): Promise<boolean> {
  const impact = await api.deletionImpact(book.id);
  return new Promise<boolean>((resolve) => {
    const backdrop = el('div', undefined, undefined, 'backdrop');
    const dialog = el('div', 'delete-dialog', undefined, 'dialog');
    dialog.setAttribute('role', 'dialog');
    dialog.append(el('h2', undefined, t('delete.title', { title: book.title })));
    const annotated = impact.highlights + impact.notes > 0;
    dialog.append(
      annotated
        ? el('p', 'delete-impact', t('delete.impact', { highlights: impact.highlights, notes: impact.notes }))
        : el('p', undefined, t('delete.noAnnotations')),
    );
    const close = (deleted: boolean): void => {
      backdrop.remove();
      resolve(deleted);
    };
    const buttons = el('div', undefined, undefined, 'row');
    if (annotated) {
      const exportLink = el('a', 'delete-export-first', t('delete.exportFirst'), 'button');
      exportLink.href = `/api/v1/books/${encodeURIComponent(book.id)}/annotations/export.md`;
      exportLink.download = '';
      buttons.append(exportLink);
    }
    const confirm = el('button', 'delete-confirm', t('delete.confirm'), 'danger');
    const cancel = el('button', 'delete-cancel', t('delete.cancel'));
    confirm.onclick = async () => {
      confirm.disabled = true;
      try {
        await api.deleteBook(book.id);
        close(true);
      } catch {
        close(false);
      }
    };
    cancel.onclick = () => close(false);
    buttons.append(confirm, cancel);
    dialog.append(buttons);
    backdrop.append(dialog);
    document.body.append(backdrop);
    cancel.focus();
  });
}
