import { api } from '../api';
import { el } from '../dom';
import { t } from '../i18n';
import { entryFrame } from './enter';

/** A request without an answer expires after 2 minutes (DESIGN.md, "Accesso"). */
const REQUEST_SECONDS = 120;

const clock = (seconds: number): string =>
  `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;

/** Waiting for the phone's answer (US-3.03, 3.04): polls every 2 seconds, shows the time left. */
export function renderWaiting(root: HTMLElement): () => void {
  const fromHash = new URLSearchParams(location.hash.split('?')[1] ?? '').get('id');
  const requestId = fromHash ?? sessionStorage.getItem('leggio.requestId');
  const startedAt = Number(sessionStorage.getItem('leggio.requestAt')) || Date.now();
  const card = el('div', undefined, undefined, 'entry-card waiting');
  const spinner = el('div', undefined, undefined, 'spinner');
  spinner.setAttribute('role', 'progressbar');
  spinner.ariaLabel = t('waiting.title');
  const message = el('p', 'waiting-message', t('waiting.title'));
  const countdown = el('p', 'waiting-countdown', undefined, 'countdown');
  card.append(spinner, message, countdown);
  root.replaceChildren(entryFrame(card));
  let timer: ReturnType<typeof setTimeout> | undefined;
  let gone = false;

  const tick = setInterval(() => {
    const left = Math.max(0, REQUEST_SECONDS - Math.floor((Date.now() - startedAt) / 1000));
    countdown.textContent = t('waiting.timeLeft', { time: clock(left) });
  }, 1000);
  countdown.textContent = t('waiting.timeLeft', { time: clock(REQUEST_SECONDS) });

  const finish = (testId: string, text: string): void => {
    clearInterval(tick);
    const retry = el('button', 'waiting-retry', t('enter.retry'));
    retry.onclick = () => (location.hash = '#/enter');
    card.replaceChildren(el('p', testId, text), retry);
  };

  const poll = async (): Promise<void> => {
    if (gone) return;
    try {
      const answer = await api.pollRequest(requestId!);
      if (gone) return;
      if (answer.status === 'approved') {
        location.hash = '#/';
        return;
      }
      if (answer.status === 'rejected') return finish('waiting-rejected', t('enter.rejected'));
      if (answer.status === 'expired') return finish('waiting-expired', t('enter.noAnswer'));
    } catch {
      if (gone) return;
      location.hash = '#/enter';
      return;
    }
    timer = setTimeout(() => void poll(), 2000);
  };
  if (requestId) void poll();
  else location.hash = '#/enter';
  return () => {
    gone = true;
    clearTimeout(timer);
    clearInterval(tick);
  };
}
