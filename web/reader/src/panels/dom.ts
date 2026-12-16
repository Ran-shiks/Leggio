export function el<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  testId?: string,
  text?: string,
): HTMLElementTagNameMap[K] {
  const e = document.createElement(tag);
  if (testId) e.dataset.testid = testId;
  if (text) e.textContent = text;
  return e;
}

const SVG = 'http://www.w3.org/2000/svg';

/** Material icon paths (24 px grid) used by the reader chrome. */
export const ICONS = {
  contents: 'M3 9h14V7H3v2zm0 4h14v-2H3v2zm0 4h14v-2H3v2zm16 0h2v-2h-2v2zm0-10v2h2V7h-2zm0 6h2v-2h-2v2z',
  search:
    'M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z',
  bookmark: 'M17 3H7c-1.1 0-1.99.9-1.99 2L5 21l7-3 7 3V5c0-1.1-.9-2-2-2zm0 15-5-2.18L7 18V5h10v13z',
  bookmarkFilled: 'M17 3H7c-1.1 0-1.99.9-1.99 2L5 21l7-3 7 3V5c0-1.1-.9-2-2-2z',
  annotations: 'M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm0 14H6l-2 2V4h16v12z',
  bookmarks:
    'M19 18l2 1V3c0-1.1-.9-2-2-2H8.99C7.89 1 7 1.9 7 3h10c1.1 0 2 .9 2 2v13zM15 5H5c-1.1 0-2 .9-2 2v16l7-3 7 3V7c0-1.1-.9-2-2-2zm0 15l-5-2.18L5 20V7h10v13z',
  add: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
  remove: 'M19 13H5v-2h14v2z',
  note: 'M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z',
  copy: 'M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z',
  close:
    'M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z',
} as const;

/** Turns a button into an icon button: the icon is drawn, the label stays in the DOM for readers and tests. */
export function iconButton<B extends HTMLElement>(button: B, path: string, label: string): B {
  const svg = document.createElementNS(SVG, 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('aria-hidden', 'true');
  const shape = document.createElementNS(SVG, 'path');
  shape.setAttribute('d', path);
  svg.append(shape);
  const text = document.createElement('span');
  text.className = 'sr-only';
  text.textContent = label;
  button.classList.add('icon-btn');
  button.ariaLabel = label;
  button.replaceChildren(svg, text);
  return button;
}

export interface Panel {
  root: HTMLElement;
  body: HTMLElement;
  open(): void;
  close(): void;
  toggle(): void;
  isOpen(): boolean;
}

const panels: Panel[] = [];

/** A side panel, hidden until opened; opening one closes the others (only one is useful at a time). */
export function makePanel(testId: string, title: string, closeLabel: string, onOpen?: () => void): Panel {
  const root = el('section', testId);
  const grip = el('div');
  grip.className = 'sheet-grip';
  root.className = 'panel';
  root.hidden = true;
  const head = el('div');
  head.className = 'panel-head';
  const heading = el('h2', undefined, title);
  const close = el('button', `${testId.replace('-panel', '')}-close`, closeLabel);
  iconButton(close, ICONS.close, closeLabel);
  head.append(heading, close);
  const body = el('div');
  body.className = 'panel-body';
  root.append(grip, head, body);
  const panel: Panel = {
    root,
    body,
    open() {
      panels.filter((p) => p !== panel).forEach((p) => p.close());
      root.hidden = false;
      onOpen?.();
    },
    close() {
      root.hidden = true;
    },
    toggle() {
      if (root.hidden) panel.open();
      else panel.close();
    },
    isOpen: () => !root.hidden,
  };
  close.onclick = panel.close;
  panels.push(panel);
  return panel;
}
