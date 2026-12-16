import { api, type DeviceDto } from '../api';
import { el } from '../dom';
import { t } from '../i18n';
import { me } from '../session';
import { shell } from '../shell';
import { demoteDialog } from './demoteDialog';

/** Device list and revoke (US-3.05). */
export async function renderDevices(root: HTMLElement): Promise<() => void> {
  const main = shell(root, 'devices', t('devices.title'));
  const list = el('div', 'devices-list');
  main.append(list);

  function row(device: DeviceDto): HTMLElement {
    const r = el('div', `device-row-${device.id}`, undefined, 'row card');
    r.dataset.connected = String(device.connected);
    const last = device.lastSeenAt
      ? t('devices.lastAccess', { when: new Date(device.lastSeenAt).toLocaleString() })
      : t('devices.lastAccess', { when: t('devices.never') });
    r.append(
      el('strong', 'device-label', device.label),
      el('span', 'device-role', t(`devices.role.${device.role}`)),
      el('span', 'device-status', t(`devices.status.${device.status}`)),
      el('span', 'device-connected', device.connected ? t('devices.connected') : t('devices.notConnected')),
      el('span', 'device-last', last),
    );
    if (device.status !== 'revoked') {
      const revoke = el('button', `device-revoke-${device.id}`, t('devices.revoke'));
      revoke.onclick = async () => {
        if (!confirm(t('devices.revokeConfirm', { label: device.label }))) return;
        await api.revokeDevice(device.id);
        await refresh();
      };
      r.append(revoke);
    }
    if (device.role === 'owner' && device.status === 'approved' && device.id !== me()?.device.id) {
      const demote = el('button', `device-demote-${device.id}`, t('devices.demote'));
      demote.onclick = async () => {
        if (await demoteDialog(device)) await refresh();
      };
      r.append(demote);
    }
    return r;
  }

  async function refresh(): Promise<void> {
    const devices = await api.listDevices();
    list.replaceChildren(...(devices.length ? devices.map(row) : [el('p', undefined, t('devices.empty'))]));
  }

  await refresh();
  const timer = setInterval(() => {
    if (!list.contains(document.activeElement)) void refresh().catch(() => undefined);
  }, 5000);
  return () => clearInterval(timer);
}
