import { stoppedPage } from '../../shared/components/stoppedPage';
import { ApiError, onUnauthorized } from './api';
import { el } from './dom';
import { connectEvents, isIdleWarning, onEvent } from './events';
import { t } from './i18n';
import { mountIdleBanner, restoreInProgress } from './pages/backupPanel';
import { renderBackup } from './pages/backup';
import { renderBookDetails } from './pages/bookDetails';
import { renderDevices } from './pages/devices';
import { renderEnter } from './pages/enter';
import { renderGuests } from './pages/guests';
import { renderLibrary } from './pages/library';
import { renderServerSettings } from './pages/serverSettings';
import { renderShelves } from './pages/shelves';
import { renderWaiting } from './pages/waiting';
import { isGuest, loadMe } from './session';
import { forbidden } from './shell';
import './style.css';

type Cleanup = void | (() => void);
type Page = (root: HTMLElement) => Cleanup | Promise<Cleanup>;

/** Hash routes: `#/enter`, `#/waiting`, `#/` (library), `#/shelves`, `#/books/<id>`, `#/devices`, `#/guests` (T4), `#/server`. */
export function pageFor(hash: string): Page {
  if (hash.startsWith('#/enter')) return renderEnter;
  if (hash.startsWith('#/waiting')) return renderWaiting;
  if (hash.startsWith('#/shelves')) return renderShelves;
  if (hash.startsWith('#/books/')) return renderBookDetails;
  if (hash.startsWith('#/devices')) return renderDevices;
  if (hash.startsWith('#/backup')) return renderBackup;
  if (hash.startsWith('#/guests')) return renderGuests;
  if (hash.startsWith('#/server')) return renderServerSettings;
  return renderLibrary;
}

const MANAGEMENT = ['#/shelves', '#/devices', '#/guests', '#/backup', '#/server', '#/books/'];
const isManagement = (hash: string) => MANAGEMENT.some((m) => hash.startsWith(m));

const isEntry = (hash: string) => hash.startsWith('#/enter') || hash.startsWith('#/waiting');

let authed = false;
let halted: 'none' | 'ended' | 'stopped' = 'none';
let cleanup: (() => void) | null = null;
let run = 0;

function root(): HTMLElement {
  return document.getElementById('app')!;
}

function endSession(): void {
  if (restoreInProgress()) return;
  if (halted === 'stopped') return;
  halted = 'ended';
  cleanup?.();
  cleanup = null;
  const link = el('a', 'session-enter', t('session.enterAgain'));
  link.href = '#/enter';
  root().replaceChildren(el('p', 'session-ended', t('session.ended')), link);
}

function serverStopped(): void {
  if (restoreInProgress()) return;
  halted = 'stopped';
  cleanup?.();
  cleanup = null;
  root().replaceChildren(
    stoppedPage('server-stopped', {
      title: t('server.stopped'),
      body: t('server.stoppedBody'),
      reload: t('server.reload'),
    }),
  );
}

async function show(): Promise<void> {
  const mine = ++run;
  document.title = t('app.title');
  if (halted === 'stopped') return;
  if (halted === 'ended' && !isEntry(location.hash)) return;
  if (isEntry(location.hash)) halted = 'none';
  cleanup?.();
  cleanup = null;
  if (!isEntry(location.hash) && !authed) {
    try {
      await loadMe();
      authed = true;
      connectEvents();
    } catch {
      if (mine === run) location.hash = '#/enter';
      return;
    }
    if (mine !== run) return;
  }
  const next = root();
  next.replaceChildren();
  if (isGuest() && isManagement(location.hash)) return forbidden(next);
  try {
    const result = await pageFor(location.hash)(next);
    if (mine !== run) result?.();
    else cleanup = result ?? null;
  } catch (error) {
    if (mine === run && error instanceof ApiError && error.status === 403) forbidden(next);
    else if (mine === run && halted === 'none') next.replaceChildren(el('p', 'page-error', t('error.load')));
  }
}

let showIdle: (() => void) | null = null;
onUnauthorized(() => (authed ? endSession() : (location.hash = '#/enter')));
onEvent((event) => {
  if (event.name === 'session.revoked') endSession();
  else if (event.name === 'server.stopping') {
    if (isIdleWarning(event.payload)) {
      showIdle ??= mountIdleBanner(document.body);
      showIdle();
    } else serverStopped();
  }
});
window.addEventListener('hashchange', () => void show());
void show();
