import { api, type DeviceDto } from '../api';
import { el } from '../dom';
import { t } from '../i18n';

/** "Move to guest": asks the guest's name, then demotes the device. Resolves true when done. */
export function demoteDialog(device: DeviceDto): Promise<boolean> {
  return new Promise<boolean>((resolve) => {
    const backdrop = el('div', undefined, undefined, 'backdrop');
    const dialog = el('div', 'demote-dialog', undefined, 'dialog');
    dialog.setAttribute('role', 'dialog');
    const name = el('input', 'demote-name');
    name.value = device.label;
    name.ariaLabel = t('devices.demoteName');
    const confirm = el('button', 'demote-confirm', t('devices.demoteConfirm'));
    const cancel = el('button', 'demote-cancel', t('guests.deleteCancel'));
    const close = (done: boolean): void => {
      backdrop.remove();
      resolve(done);
    };
    confirm.onclick = async () => {
      confirm.disabled = true;
      try {
        await api.demoteDevice(device.id, name.value.trim() || device.label);
        close(true);
      } catch {
        close(false);
      }
    };
    cancel.onclick = () => close(false);
    const row = el('div', undefined, undefined, 'row');
    row.append(confirm, cancel);
    dialog.append(
      el('h2', undefined, t('devices.demote')),
      el('label', undefined, t('devices.demoteName')),
      name,
      row,
    );
    backdrop.append(dialog);
    document.body.append(backdrop);
    name.focus();
  });
}
