import { api, type ServerSettingsDto } from '../api';
import { el } from '../dom';
import { emitLocal } from '../events';
import { t } from '../i18n';
import { shell } from '../shell';
import { renderBackupPanel } from './backupPanel';

type NumberField = 'idleTimeoutMin' | 'maxClients' | 'maxUploadMb' | 'port' | 'backupReminderDays';

const FIELDS: [
  NumberField,
  string,
  'server.idleTimeout' | 'server.maxClients' | 'server.maxUpload' | 'server.port' | 'backup.reminderDays',
][] = [
  ['idleTimeoutMin', 'server-idle-timeout', 'server.idleTimeout'],
  ['maxClients', 'server-max-clients', 'server.maxClients'],
  ['maxUploadMb', 'server-max-upload-mb', 'server.maxUpload'],
  ['port', 'server-port', 'server.port'],
  ['backupReminderDays', 'backup-reminder-days', 'backup.reminderDays'],
];

/** Server settings and the Stop button (US-3.11). */
export async function renderServerSettings(root: HTMLElement): Promise<void> {
  const settings = await api.getServerSettings();
  const main = shell(root, 'server', t('server.title'));
  const form = el('form', undefined, undefined, 'card');
  const inputs = new Map<NumberField, HTMLInputElement>();
  for (const [field, testId, label] of FIELDS) {
    const input = el('input', testId);
    input.type = 'number';
    input.min = field === 'backupReminderDays' ? '0' : '1';
    input.value = String(settings[field]);
    input.ariaLabel = t(label);
    inputs.set(field, input);
    const wrap = el('label', undefined, undefined, 'field');
    wrap.append(el('span', undefined, t(label)), input);
    form.append(wrap);
  }
  const status = el('p', 'server-status');
  status.hidden = true;
  const save = el('button', 'server-settings-save', t('server.save'));
  save.type = 'submit';
  form.append(save, status);

  form.onsubmit = async (event) => {
    event.preventDefault();
    const next: ServerSettingsDto = { ...settings };
    for (const [field, input] of inputs) next[field] = Number(input.value);
    try {
      Object.assign(settings, await api.putServerSettings(next));
      status.textContent = t('server.saved');
    } catch {
      status.textContent = t('server.failed');
    }
    status.hidden = false;
  };

  const stop = el('button', 'server-stop', t('server.stop'), 'danger');
  const ask = el('div', undefined, undefined, 'row');
  ask.hidden = true;
  const confirmStop = el('button', 'server-stop-confirm', t('server.stopConfirm'), 'danger');
  const cancelStop = el('button', 'server-stop-cancel', t('server.stopCancel'));
  ask.append(el('span', undefined, t('server.stopAsk')), confirmStop, cancelStop);
  stop.onclick = () => ((stop.hidden = true), (ask.hidden = false));
  cancelStop.onclick = () => ((stop.hidden = false), (ask.hidden = true));
  confirmStop.onclick = async () => {
    try {
      await api.stopServer();
    } catch {
      return;
    }
    emitLocal({ name: 'server.stopping', payload: { inSeconds: 0, reason: 'stop' } });
  };
  main.append(form, stop, ask);
  renderBackupPanel(main);
}
