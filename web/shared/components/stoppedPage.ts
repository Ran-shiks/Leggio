/** The "server stopped" page: a dark card with the logo, a title, one line of help and a Reload button. */
export interface StoppedText {
  title: string;
  body: string;
  reload: string;
}

export function stoppedPage(testId: string, text: StoppedText): HTMLElement {
  const page = document.createElement('div');
  page.className = 'stopped-page theme-dark';
  page.dataset.testid = testId;
  const card = document.createElement('div');
  card.className = 'stopped-card';
  const mark = document.createElement('img');
  mark.src = '/leggio-mark-dark.svg';
  mark.alt = '';
  mark.width = 56;
  mark.height = 56;
  const title = document.createElement('h1');
  title.textContent = text.title;
  const body = document.createElement('p');
  body.textContent = text.body;
  const reload = document.createElement('button');
  reload.type = 'button';
  reload.textContent = text.reload;
  reload.onclick = () => location.reload();
  card.append(mark, title, body, reload);
  page.append(card);
  return page;
}
