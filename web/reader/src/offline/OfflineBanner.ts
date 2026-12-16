import { t } from '../i18n';
import { el } from '../panels/dom';
import type { SyncClient } from './SyncClient';
import type { SyncState } from './types';

/**
 * The visible parts of the offline feature, mounted by the reader on the PC (HttpHost only). Hooks (the design notes "T5 hooks"):
 * `offline-banner` (text `offline.banner`, shown while state is `offline` or a queue is waiting), `queued-changes`
 * (`data-count`, text `offline.queued.*`), `sync-status` (`data-state`).
 */
export function mountOfflineBanner(root: HTMLElement, sync: SyncClient): void {
  const box = el('div');
  box.className = 'pc-offline';
  const banner = el('div', 'offline-banner', t('offline.banner'));
  banner.className = 'pc-banner';
  const queued = el('div', 'queued-changes');
  queued.className = 'pc-banner';
  const status = el('div', 'sync-status');
  status.className = 'pc-sync-status';
  box.append(banner, queued, status);
  root.append(box);

  let count = 0;
  let state: SyncState = sync.state;
  const render = (): void => {
    banner.hidden = !(state === 'offline' || count > 0);
    queued.hidden = count === 0;
    if (count > 0) {
      queued.dataset.count = String(count);
      queued.textContent = t(count === 1 ? 'offline.queued.one' : 'offline.queued.other', { count });
    } else {
      delete queued.dataset.count;
    }
    status.dataset.state = state;
    status.textContent =
      state === 'syncing'
        ? t('offline.syncing')
        : state === 'synced'
          ? t('offline.synced')
          : state === 'error'
            ? t('offline.syncFailed')
            : '';
  };
  sync.onState((next) => {
    state = next;
    render();
  });
  sync.queue.onChange((n) => {
    count = n;
    render();
  });
  void sync.queue.count().then((n) => {
    count = n;
    render();
  });
  render();
}

/**
 * Builds `idle-banner` ("The server will stop in 2 minutes", button `idle-keep-running`) and returns the function that
 * shows it. The button sends one `GET /api/v1/me` (any request is activity) and hides the banner.
 */
export function mountIdleBanner(root: HTMLElement): () => void {
  const banner = el('div', 'idle-banner');
  banner.className = 'pc-banner pc-idle';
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
