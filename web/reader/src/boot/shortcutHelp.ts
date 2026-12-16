import { t, type MessageKey } from '../i18n';
import { el } from '../panels/dom';

/** The keyboard shortcuts of the PC reader (US-3.09). Every key is drawn as its own <kbd>. */
const SHORTCUTS: [string[], MessageKey][] = [
  [['←'], 'help.previous'],
  [['→'], 'help.next'],
  [['1', '…', '5'], 'help.highlight'],
  [['N'], 'help.note'],
  [['B'], 'help.bookmark'],
  [['Ctrl', 'F'], 'help.search'],
  [['Ctrl', 'Enter'], 'help.save'],
  [['Esc'], 'help.cancel'],
  [['?'], 'help.help'],
];

/** The list of shortcuts, opened with `?` and closed with Escape (US-3.15). */
export function createShortcutHelp(): { toggle(): void } {
  const dialog = el('dialog');
  dialog.className = 'shortcut-help';
  dialog.ariaLabel = t('help.title');
  dialog.append(el('h2', undefined, t('help.title')));
  const list = el('dl');
  for (const [keys, label] of SHORTCUTS) {
    const row = el('div');
    const term = el('dt');
    keys.forEach((key, i) => {
      if (key === '…') term.append(document.createTextNode('–'));
      else term.append(el('kbd', undefined, key));
      if (i < keys.length - 1 && keys[i + 1] !== '…' && key !== '…')
        term.append(document.createTextNode(' + '));
    });
    row.append(term, el('dd', undefined, t(label)));
    list.append(row);
  }
  dialog.append(list);
  const close = el('button', 'shortcut-help-close', t('help.close'));
  close.onclick = () => dialog.close();
  dialog.append(close);
  document.body.append(dialog);
  return {
    toggle() {
      if (dialog.open) dialog.close();
      else dialog.showModal();
    },
  };
}
