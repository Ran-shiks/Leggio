import { t } from '../i18n';
import { el, makePanel, type Panel } from '../panels/dom';
import type { BookReader, TocItem } from '../reader/BookReader';

/** Table of contents: nested tree with the current chapter marked; PDFs also get a "Go to page" box. */
export function createTocPanel(reader: BookReader, isPdf: boolean, pageCount: () => number): Panel {
  const panel = makePanel('toc-panel', t('toc.title'), t('toc.close'), () => void render());
  let items: TocItem[] | null = null;

  const list = (nodes: TocItem[], currentId: string | null): HTMLElement => {
    const ul = el('ul');
    for (const node of nodes) {
      const li = el('li', 'toc-entry');
      if (node.id === currentId) li.dataset.current = 'true';
      const label = el('button', 'toc-label', node.label);
      label.onclick = () => {
        panel.close();
        void reader.goToTocItem(node.id);
      };
      li.append(label);
      if (node.children.length) {
        const kids = el('div', 'toc-children');
        kids.append(list(node.children, currentId));
        li.append(kids);
      }
      ul.append(li);
    }
    return ul;
  };

  async function render(): Promise<void> {
    items ??= await reader.toc();
    const parts: HTMLElement[] = [];
    if (isPdf) {
      const input = el('input', 'toc-goto-input');
      input.type = 'number';
      input.min = '1';
      input.max = String(pageCount());
      input.ariaLabel = t('toc.gotoLabel');
      input.placeholder = t('toc.gotoLabel');
      input.onkeydown = (e) => {
        if (e.key !== 'Enter' || !input.value) return;
        panel.close();
        void reader.goToPage(Number(input.value));
      };
      parts.push(input);
    }
    if (items.length) parts.push(list(items, reader.currentTocId()));
    else if (!isPdf) parts.push(el('p', undefined, t('toc.empty')));
    panel.body.replaceChildren(...parts);
  }
  return panel;
}
