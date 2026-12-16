import { el } from '../dom';
import { t } from '../i18n';

let restoreStarted = false;

/** True once a restore was confirmed: the restart that follows ends sessions and the socket, and the page keeps its message. */
export function restoreInProgress(): boolean {
  return restoreStarted;
}

type ErrorKey = 'backup.notLeggio' | 'backup.newerVersion' | 'backup.failed';

async function errorKey(res: Response): Promise<ErrorKey> {
  try {
    const code = ((await res.json()) as { error?: { code?: string } }).error?.code;
    if (code === 'not_a_backup') return 'backup.notLeggio';
    if (code === 'backup_too_new') return 'backup.newerVersion';
  } catch {
    /* no JSON body */
  }
  return 'backup.failed';
}

/**
 * Backup and restore controls of the server settings page (US-5.04, admin only). Hooks (the design notes "T5 hooks"):
 * `backup-panel`, `backup-download`, `restore-input`, `restore-warning`, `restore-confirm`, `restore-cancel`,
 * `restore-status` (`data-state` restoring | done | error), `restore-error`.
 */
export function renderBackupPanel(main: HTMLElement): void {
  const panel = el('section', 'backup-panel', undefined, 'card');
  panel.append(el('h2', undefined, t('backup.title')));

  const download = el('a', 'backup-download', t('backup.download'));
  download.href = '/api/v1/backup';
  download.download = '';
  panel.append(download);

  const input = el('input', 'restore-input');
  input.type = 'file';
  input.accept = '.zip';
  input.ariaLabel = t('backup.restoreChoose');
  const choose = el('label', undefined, undefined, 'field');
  choose.append(el('span', undefined, t('backup.restoreChoose')), input);

  const warning = el('div', 'restore-warning', undefined, 'row');
  warning.hidden = true;
  const confirm = el('button', 'restore-confirm', t('backup.restoreConfirm'), 'danger');
  const cancel = el('button', 'restore-cancel', t('backup.restoreCancel'));
  const warningText = el('span', undefined, t('backup.restoreWarning'));
  warning.append(warningText, confirm, cancel);

  const status = el('p', 'restore-status');
  status.hidden = true;
  const refusal = el('p', 'restore-error');
  refusal.hidden = true;

  const show = (state: 'restoring' | 'done' | 'error', text: string): void => {
    status.hidden = false;
    status.dataset.state = state;
    status.textContent = text;
    refusal.hidden = state !== 'error';
    refusal.textContent = state === 'error' ? text : '';
  };

  input.onchange = () => {
    warning.hidden = !input.files?.length;
    status.hidden = true;
    refusal.hidden = true;
  };
  cancel.onclick = () => {
    input.value = '';
    warning.hidden = true;
  };
  confirm.onclick = async () => {
    const file = input.files?.[0];
    if (!file) return;
    warning.hidden = true;
    restoreStarted = true;
    show('restoring', t('backup.restoring'));
    try {
      const res = await fetch('/api/v1/backup/restore', {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'content-type': 'application/zip' },
        body: file,
      });
      if (res.ok) {
        show('done', t('backup.restored'));
        const enter = el('a', 'restore-enter', t('session.enterAgain'));
        enter.href = '#/enter';
        status.append(' ', enter);
        return;
      }
      restoreStarted = false;
      show('error', t(await errorKey(res)));
    } catch {
      restoreStarted = false;
      show('error', t('backup.failed'));
    }
  };

  panel.append(choose, warning, status, refusal);
  main.append(panel);
}

/**
 * Idle warning (US-5.03) on every library page: `idle-banner` with `idle.warning`, button `idle-keep-running` (one
 * `GET /api/v1/me`). Returns the function that shows it (called when `server.stopping` with reason idle arrives).
 */
export function mountIdleBanner(root: HTMLElement): () => void {
  const banner = el('div', 'idle-banner', undefined, 'idle-banner');
  banner.hidden = true;
  const keep = el('button', 'idle-keep-running', t('idle.keepRunning'));
  banner.append(el('span', undefined, t('idle.warning')), keep);
  keep.onclick = () => {
    banner.hidden = true;
    void fetch('/api/v1/me', { credentials: 'same-origin' }).catch(() => undefined);
  };
  root.append(banner);
  return () => {
    banner.hidden = false;
  };
}
