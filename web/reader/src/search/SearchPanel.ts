import { t } from '../i18n';
import { el, makePanel, type Panel } from '../panels/dom';
import type { BookReader, SearchHit } from '../reader/BookReader';

/** Search inside the book: results come in book order, each with its context and location. */
export function createSearchPanel(reader: BookReader): Panel {
  let abort: AbortController | null = null;
  const input = el('input', 'search-input');
  input.type = 'search';
  input.placeholder = t('search.placeholder');
  input.ariaLabel = t('search.placeholder');
  const results = el('ol');
  const panel = makePanel('search-panel', t('search.title'), t('search.close'), () => {
    input.focus();
    void checkText();
  });
  panel.root.dataset.state = 'idle';
  panel.body.append(input, results);

  let message: HTMLElement | null = null;
  const show = (text: string | null): void => {
    message?.remove();
    message = null;
    if (text === null) return;
    message = el('p', 'search-message', text);
    input.after(message);
  };

  async function checkText(): Promise<void> {
    if (await reader.canSearch()) return;
    input.disabled = true;
    show(t('search.noText'));
    panel.root.dataset.state = 'done';
  }

  function addHit(hit: SearchHit): void {
    const item = el('li', 'search-result');
    const context = el('div', 'search-result-context');
    const mark = document.createElement('mark');
    mark.textContent = hit.match;
    context.append(hit.pre, mark, hit.post);
    const location = el('div', 'search-result-location', hit.location);
    item.append(context, location);
    item.onclick = () => void reader.goToHit(hit);
    results.append(item);
  }

  async function run(): Promise<void> {
    const term = input.value.trim();
    abort?.abort();
    reader.clearSearch();
    results.replaceChildren();
    show(null);
    if (!term || input.disabled) {
      panel.root.dataset.state = 'idle';
      return;
    }
    const mine = new AbortController();
    abort = mine;
    panel.root.dataset.state = 'searching';
    let count = 0;
    await reader.search(
      term,
      (hit) => {
        if (mine.signal.aborted) return;
        count++;
        addHit(hit);
      },
      mine.signal,
    );
    if (mine.signal.aborted) return;
    if (count === 0) show(t('search.noResults', { term }));
    panel.root.dataset.state = 'done';
  }

  input.onkeydown = (e) => {
    if (e.key === 'Enter') void run();
    e.stopPropagation(); // typing must not turn pages
  };
  return panel;
}
