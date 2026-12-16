import { stoppedPage } from '../../../shared/components/stoppedPage';
import { icon } from '../../../shared/components/icons';
import type { Host, HostEvent, Locator } from '../host/Host';
import { t } from '../i18n';
import { el } from '../panels/dom';
import { mountIdleBanner } from '../offline/OfflineBanner';

interface StatePayload {
  bookId: string;
  locator: Locator | null;
  progression: number;
  deviceLabel?: string;
}

/** A full-page message that replaces the reader (session gone, server stopped). */
function cover(testId: string, text: string, link?: { href: string; label: string }): void {
  if (document.querySelector('.pc-cover')) return;
  const box = el('div', testId);
  box.className = 'pc-cover';
  box.append(el('p', undefined, text));
  if (link) {
    const a = el('a', undefined, link.label);
    a.href = link.href;
    box.append(a);
  }
  document.body.append(box);
}

/**
 * What only the PC browser has (HttpHost): the offline banner, the "go there?" offer when another device reads
 * further (the page does not move by itself), and the end-of-session and server-stopped pages.
 */
export function wirePcShell(host: Host, bookId: string, goTo: (locator: Locator) => Promise<void>): void {
  const banner = el('div', 'connection-banner', t('connection.offline'));
  banner.className = 'pc-banner';
  banner.prepend(icon('offline'));
  banner.hidden = true;
  document.body.append(banner);
  const showIdle = mountIdleBanner(document.body);
  let offer: HTMLElement | null = null;

  const closeOffer = (): void => {
    offer?.remove();
    offer = null;
  };

  const showOffer = (state: StatePayload): void => {
    closeOffer();
    const percent = Math.round(state.progression * 100);
    const chapter = state.locator?.chapter;
    const box = el('div', 'reader-offer');
    box.className = 'pc-offer';
    box.setAttribute('role', 'alert');
    box.append(
      el(
        'span',
        undefined,
        chapter ? t('offer.text', { percent, chapter }) : t('offer.textNoChapter', { percent }),
      ),
    );
    const go = el('button', 'offer-go', t('offer.go'));
    const stay = el('button', 'offer-stay', t('offer.stay'));
    go.onclick = () => {
      closeOffer();
      if (state.locator) void goTo(state.locator);
    };
    stay.onclick = closeOffer;
    box.append(go, stay);
    document.body.append(box);
    offer = box;
  };

  const endSession = (): void => {
    closeOffer();
    cover('session-ended', t('session.ended'), { href: '/#/enter', label: t('session.enter') });
  };

  host.subscribe?.((event: HostEvent) => {
    if (event.name === 'connection') banner.hidden = (event.payload as { online: boolean }).online;
    else if (event.name === 'state.changed') {
      const state = event.payload as StatePayload;
      if (state.bookId === bookId) showOffer(state);
    } else if (event.name === 'session.revoked' || event.name === 'unauthorized') endSession();
    else if (event.name === 'server.stopping') {
      const stopping = event.payload as { reason?: string; inSeconds?: number } | null;
      if (stopping?.reason === 'idle' && (stopping.inSeconds ?? 0) > 0) showIdle();
      else if (!document.querySelector('.stopped-page')) {
        closeOffer();
        document.body.append(
          stoppedPage('server-stopped', {
            title: t('server.stopped'),
            body: t('server.stoppedBody'),
            reload: t('server.reload'),
          }),
        );
      }
    }
  });
}
