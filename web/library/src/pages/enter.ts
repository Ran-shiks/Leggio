import { logoMark } from '../../../shared/components/icons';
import { api, ApiError, STORAGE } from '../api';
import { el } from '../dom';
import { t } from '../i18n';

const DIGITS = 6;

/** Message for a refused join. The "too many devices" text comes from the server because it holds the limit. */
export function joinErrorText(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.code === 'wrong_code') return t('enter.wrongCode');
    if (error.code === 'too_many_attempts') return t('enter.tooManyAttempts');
    if (error.code === 'too_many_devices') return error.message;
  }
  return t('enter.failed');
}

/** The entry page frame: logo above a centred 400 px card. */
export function entryFrame(card: HTMLElement): HTMLElement {
  const page = el('div', undefined, undefined, 'entry');
  const brand = el('div', undefined, undefined, 'entry-brand');
  brand.append(logoMark(48), el('span', undefined, t('app.title')));
  page.append(brand, card);
  return page;
}

/**
 * Six boxes for the digits. One real input (`enter-code`, maxlength 6) lies over them: typing moves from box to
 * box by itself, pasting "481902" fills all of them, and screen readers and password managers see one field.
 */
function codeField(): { root: HTMLElement; input: HTMLInputElement } {
  const root = el('div', undefined, undefined, 'code-entry');
  const boxes = Array.from({ length: DIGITS }, () => {
    const box = el('div', undefined, undefined, 'code-box');
    box.setAttribute('aria-hidden', 'true');
    return box;
  });
  const input = el('input', 'enter-code');
  input.inputMode = 'numeric';
  input.maxLength = DIGITS;
  input.autocomplete = 'one-time-code';
  input.ariaLabel = t('enter.code');
  const draw = (): void => {
    boxes.forEach((box, i) => {
      box.textContent = input.value[i] ?? '';
      box.dataset.active = String(
        document.activeElement === input && i === Math.min(input.value.length, DIGITS - 1),
      );
    });
  };
  input.addEventListener('input', () => {
    const digits = input.value.replace(/\D/g, '').slice(0, DIGITS);
    if (digits !== input.value) input.value = digits;
    draw();
  });
  input.addEventListener('focus', draw);
  input.addEventListener('blur', draw);
  root.append(...boxes, input);
  draw();
  return { root, input };
}

/** Entry page (US-3.03): the 6-digit code and, for a browser never approved, a name. */
export function renderEnter(root: HTMLElement): void {
  const known = !!localStorage.getItem(STORAGE.deviceId) && !!localStorage.getItem(STORAGE.deviceSecret);
  const form = el('form', undefined, undefined, 'entry-card');
  form.append(el('h1', undefined, t('enter.title')));

  const code = codeField();
  const codeLabel = el('div', undefined, undefined, 'field');
  codeLabel.append(
    el('span', undefined, t('enter.code')),
    code.root,
    el('p', undefined, t('enter.codeHint'), 'hint'),
  );
  form.append(codeLabel);

  let name: HTMLInputElement | null = null;
  if (!known) {
    name = el('input', 'enter-name');
    name.maxLength = 40;
    name.ariaLabel = t('enter.name');
    const nameLabel = el('label', undefined, undefined, 'field');
    nameLabel.append(el('span', undefined, t('enter.name')), name);
    form.append(nameLabel);
  }

  const error = el('p', 'enter-error', undefined, 'error');
  error.hidden = true;
  const submit = el('button', 'enter-submit', t('enter.submit'));
  submit.type = 'submit';
  form.append(error, submit);
  root.replaceChildren(entryFrame(form));
  code.input.focus();

  form.onsubmit = async (event) => {
    event.preventDefault();
    error.hidden = true;
    submit.disabled = true;
    try {
      const answer = await api.join(
        code.input.value.trim(),
        known ? null : name?.value.trim() || t('enter.defaultName'),
      );
      if (answer.status === 'entered') {
        location.hash = '#/';
        return;
      }
      localStorage.setItem(STORAGE.deviceId, answer.deviceId);
      localStorage.setItem(STORAGE.deviceSecret, answer.deviceSecret);
      sessionStorage.setItem('leggio.requestId', answer.requestId);
      sessionStorage.setItem('leggio.requestAt', String(Date.now()));
      location.hash = `#/waiting?id=${encodeURIComponent(answer.requestId)}`;
    } catch (e) {
      error.textContent = joinErrorText(e);
      error.hidden = false;
    } finally {
      submit.disabled = false;
    }
  };
}
