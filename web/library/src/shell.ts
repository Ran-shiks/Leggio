import { icon, logoMark, type IconName } from '../../shared/components/icons';
import { api } from './api';
import { el } from './dom';
import { t } from './i18n';
import { isGuest, me } from './session';

export type NavKey = 'library' | 'shelves' | 'devices' | 'guests' | 'backup' | 'server';

const LINKS: [NavKey, string][] = [
  ['library', '#/'],
  ['shelves', '#/shelves'],
  ['guests', '#/guests'],
  ['devices', '#/devices'],
  ['backup', '#/backup'],
  ['server', '#/server'],
];

interface ShellOptions {
  /** The library uses the whole width; management pages sit in a centred column of at most 720 px. */
  wide?: boolean;
}

function brand(): HTMLElement {
  const box = el('div', undefined, undefined, 'brand');
  box.append(logoMark(32), el('span', undefined, t('app.title')));
  return box;
}

function sidebar(active: NavKey | null): HTMLElement {
  const aside = el('aside', undefined, undefined, 'sidebar');
  const nav = el('nav', undefined, undefined, 'nav');
  for (const [key, href] of LINKS) {
    if (key !== 'library' && isGuest()) continue;
    const link = el('a', `nav-${key}`, undefined);
    link.append(icon(key as IconName), el('span', undefined, t(`nav.${key}`)));
    link.href = href;
    if (key === active) link.ariaCurrent = 'page';
    nav.append(link);
  }
  const profile = me()?.profile;
  const who = el('div', undefined, undefined, 'who');
  if (profile) {
    who.append(
      el('span', 'profile-name', profile.name, 'name'),
      el('span', 'profile-role', profile.role === 'owner' ? t('role.admin') : t('role.guest'), 'role'),
    );
  }
  const signOut = el('button', 'sign-out', t('nav.signOut'), 'text');
  signOut.onclick = async () => {
    try {
      await api.logout();
    } finally {
      location.hash = '#/enter';
      location.reload();
    }
  };
  aside.append(brand(), nav, el('div', undefined, undefined, 'sidebar-foot'));
  aside.querySelector('.sidebar-foot')!.append(who, signOut);
  return aside;
}

/** Draws the sidebar (a bottom bar below 840 px) into `root` and returns the empty area for the page. */
export function shell(
  root: HTMLElement,
  active: NavKey | null,
  heading: string,
  options: ShellOptions = {},
): HTMLElement {
  const main = el('main', undefined, undefined, options.wide ? 'content' : 'content narrow');
  const head = el('div', undefined, undefined, 'page-head');
  head.append(el('h1', undefined, heading));
  main.append(head);
  const frame = el('div', undefined, undefined, 'app-shell');
  frame.append(sidebar(active), main);
  root.replaceChildren(frame);
  return main;
}

/** The page of a route the role may not open. */
export function forbidden(root: HTMLElement): void {
  const main = shell(root, null, t('forbidden.title'));
  const page = el('section', 'forbidden-page');
  page.append(el('p', 'forbidden-message', t('forbidden.message')));
  main.append(page);
}
