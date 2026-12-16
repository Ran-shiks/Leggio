import { t } from '../i18n';
import { shell } from '../shell';
import { renderBackupPanel } from './backupPanel';

/** Backup and restore on a page of their own (sidebar entry "Backup"); the server page keeps the same panel. */
export function renderBackup(root: HTMLElement): void {
  renderBackupPanel(shell(root, 'backup', t('backup.title')));
}
