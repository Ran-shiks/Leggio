import { api, type DeviceDto, type GuestDto, type ShelfDto } from '../api';
import { el } from '../dom';
import { t } from '../i18n';
import { shell } from '../shell';

const lastAccess = (g: GuestDto): string =>
  t('guests.lastAccess', {
    when: g.lastAccessAt ? new Date(g.lastAccessAt).toLocaleString() : t('guests.never'),
  });

/** Guest list (`#/guests`) and one guest (`#/guests/<profileId>`), admin only (US-4.07). Hooks: the design notes "T4 hooks". */
export async function renderGuests(root: HTMLElement): Promise<() => void> {
  const id = decodeURIComponent(location.hash.replace('#/guests', '').replace(/^\//, '').split('?')[0]);
  return id ? renderGuest(root, id) : renderList(root);
}

async function renderList(root: HTMLElement): Promise<() => void> {
  const main = shell(root, 'guests', t('guests.title'));
  const list = el('div', 'guests-list');
  main.append(list);
  const open = (g: GuestDto): void => void (location.hash = `#/guests/${encodeURIComponent(g.id)}`);

  function row(g: GuestDto, shelves: ShelfDto[]): HTMLElement {
    const r = el('div', `guest-row-${g.id}`, undefined, 'row card');
    r.onclick = () => open(g);
    const names = shelves.filter((s) => g.shelfIds.includes(s.id)).map((s) => s.name);
    const permissions = [
      g.canDownload ? t('guests.download') : '',
      g.canUpload ? t('guests.upload') : '',
    ].filter(Boolean);
    const openButton = el('button', `guest-open-${g.id}`, t('guests.title'));
    openButton.ariaLabel = g.name;
    openButton.onclick = (e) => {
      e.stopPropagation();
      open(g);
    };
    r.append(
      el('strong', 'guest-name', g.name),
      el('span', 'guest-devices', g.devices.map((d) => d.label).join(', ')),
      el('span', 'guest-shelves', names.join(', ')),
      el('span', 'guest-permissions', permissions.join(', ') || t('guests.noPermissions')),
      el('span', 'guest-last-access', lastAccess(g)),
      openButton,
    );
    return r;
  }

  async function refresh(): Promise<void> {
    const [guests, shelves] = await Promise.all([api.listGuests(), api.listShelves()]);
    list.replaceChildren(
      ...(guests.length ? guests.map((g) => row(g, shelves)) : [el('p', 'guests-empty', t('guests.empty'))]),
    );
  }

  await refresh();
  const timer = setInterval(() => void refresh().catch(() => undefined), 3000);
  return () => clearInterval(timer);
}

async function renderGuest(root: HTMLElement, id: string): Promise<() => void> {
  const main = shell(root, 'guests', t('guests.title'));
  const [guests, shelves] = await Promise.all([api.listGuests(), api.listShelves()]);
  let guest = guests.find((g) => g.id === id);
  const back = el('a', undefined, t('guests.back'));
  back.href = '#/guests';
  if (!guest) {
    main.append(back, el('p', 'guests-empty', t('guests.empty')));
    return () => undefined;
  }

  const name = el('input', 'guest-name-input');
  name.ariaLabel = t('guests.name');
  const save = el('button', 'guest-name-save', t('guests.rename'));
  const nameRow = el('div', undefined, undefined, 'row');
  nameRow.append(name, save);

  const shelfBoxes = new Map<string, HTMLInputElement>();
  const shelfList = el('div', undefined, undefined, 'card');
  shelfList.append(el('h2', undefined, t('guests.shelves')));
  const checkbox = (testId: string, label: string): { box: HTMLInputElement; label: HTMLElement } => {
    const box = el('input', testId);
    box.type = 'checkbox';
    const wrap = el('label', undefined, undefined, 'row');
    wrap.append(box, document.createTextNode(label));
    return { box, label: wrap };
  };
  const sharedIds = (): string[] => shelves.filter((s) => shelfBoxes.get(s.id)!.checked).map((s) => s.id);
  for (const s of shelves) {
    const c = checkbox(`guest-shelf-${s.id}`, s.name);
    shelfBoxes.set(s.id, c.box);
    c.box.onchange = async () => {
      c.box.ariaBusy = 'true';
      try {
        await api.putGuestShelves(id, sharedIds());
      } catch {
        c.box.checked = !c.box.checked;
      } finally {
        c.box.ariaBusy = 'false';
      }
    };
    shelfList.append(c.label);
  }

  const download = checkbox('guest-can-download', t('guests.download'));
  const upload = checkbox('guest-can-upload', t('guests.upload'));
  const permissions = el('div', undefined, undefined, 'card');
  permissions.append(download.label, upload.label);
  const permit = (box: HTMLInputElement, key: 'canDownload' | 'canUpload'): void => {
    box.onchange = async () => {
      box.ariaBusy = 'true';
      try {
        await api.patchGuest(id, { [key]: box.checked });
      } catch {
        box.checked = !box.checked;
      } finally {
        box.ariaBusy = 'false';
      }
    };
  };
  permit(download.box, 'canDownload');
  permit(upload.box, 'canUpload');

  const devices = el('div', undefined, undefined, 'card');
  const drawDevices = (list: DeviceDto[]): void => {
    devices.replaceChildren(el('h2', undefined, t('guests.devices')));
    const live = list.filter((d) => d.status !== 'revoked');
    if (!live.length) devices.append(el('p', undefined, t('guests.noDevices')));
    for (const d of live) {
      const r = el('div', `guest-device-${d.id}`, undefined, 'row');
      const revoke = el('button', `guest-device-revoke-${d.id}`, t('guests.revoke'));
      revoke.onclick = async () => {
        if (!confirm(t('guests.revokeConfirm', { label: d.label }))) return;
        await api.revokeDevice(d.id);
        await reload();
      };
      r.append(el('span', undefined, d.label), revoke);
      devices.append(r);
    }
  };

  const remove = el('button', 'guest-delete', t('guests.delete'), 'danger');
  remove.onclick = () => confirmDeleteGuest(guest!, () => (location.hash = '#/guests'));

  function fill(g: GuestDto): void {
    guest = g;
    if (document.activeElement !== name) name.value = g.name;
    for (const [shelfId, box] of shelfBoxes) {
      if (box.ariaBusy !== 'true') box.checked = g.shelfIds.includes(shelfId);
    }
    download.box.checked = g.canDownload;
    upload.box.checked = g.canUpload;
    drawDevices(g.devices);
  }

  async function reload(): Promise<void> {
    const found = (await api.listGuests()).find((g) => g.id === id);
    if (found) fill(found);
    else location.hash = '#/guests';
  }

  save.onclick = async () => {
    const wanted = name.value.trim();
    if (!wanted) return;
    fill(await api.patchGuest(id, { name: wanted }));
  };

  main.append(back, nameRow, shelfList, permissions, devices, remove);
  fill(guest);
  const timer = setInterval(() => {
    if (!main.contains(document.activeElement) || document.activeElement === document.body)
      void reload().catch(() => undefined);
  }, 3000);
  return () => clearInterval(timer);
}

function confirmDeleteGuest(guest: GuestDto, done: () => void): void {
  const backdrop = el('div', undefined, undefined, 'backdrop');
  const dialog = el('div', 'guest-delete-dialog', undefined, 'dialog');
  dialog.setAttribute('role', 'dialog');
  dialog.append(el('h2', undefined, t('guests.deleteTitle', { name: guest.name })));
  if (guest.highlights + guest.notes > 0) {
    dialog.append(
      el(
        'p',
        'guest-delete-impact',
        t('guests.deleteImpact', { highlights: guest.highlights, notes: guest.notes }),
      ),
    );
  } else dialog.append(el('p', undefined, t('guests.noImpact')));
  const confirmButton = el('button', 'guest-delete-confirm', t('guests.deleteConfirm'), 'danger');
  const cancel = el('button', 'guest-delete-cancel', t('guests.deleteCancel'));
  confirmButton.onclick = async () => {
    confirmButton.disabled = true;
    try {
      await api.deleteGuest(guest.id);
      backdrop.remove();
      done();
    } catch {
      backdrop.remove();
    }
  };
  cancel.onclick = () => backdrop.remove();
  const row = el('div', undefined, undefined, 'row');
  row.append(confirmButton, cancel);
  dialog.append(row);
  backdrop.append(dialog);
  document.body.append(backdrop);
  cancel.focus();
}
