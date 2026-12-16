/** US-1.15: turning pages with a finger. Listens on the reader document and on every book document. */

/** Travel of the dominant axis that turns the page; anything shorter does nothing. */
const TURN_PX = 80;

/** Things a gesture must leave alone: controls, panels, dialogs, the bottom bar, drawn highlights. */
export const INTERACTIVE =
  'button,a,input,select,textarea,label,[role=dialog],.panel,.bar,.top-bar,.topbar,.lg-dialog,.lg-menu,.lg-notice,[data-annotation-id]';

export interface SwipeOptions {
  /** The element carrying `data-scroll-mode` (and, for PDF, `data-zoom`). */
  container: HTMLElement;
  next(): void;
  prev(): void;
}

const documents = new Set<Document>([document]);

function selectionActive(): boolean {
  for (const d of documents) {
    const s = d.getSelection();
    if (s && !s.isCollapsed && s.toString() !== '') return true;
  }
  return false;
}

/** The deepest element under a viewport point, looking inside the book documents. */
function elementAt(x: number, y: number): Element | null {
  for (const d of documents) {
    const frame = d.defaultView?.frameElement;
    if (!frame) continue;
    const r = frame.getBoundingClientRect();
    if (x >= r.left && x <= r.right && y >= r.top && y <= r.bottom) {
      const hit = d.elementFromPoint(x - r.left, y - r.top);
      if (hit) return hit;
    }
  }
  return document.elementFromPoint(x, y);
}

/** For the Android shell: is a tap at this viewport point free to turn the page or toggle the bars? */
export function tapIsOnPage(x: number, y: number): boolean {
  return !selectionActive() && !elementAt(x, y)?.closest(INTERACTIVE);
}

/** Starts watching one document (the reader's own or a book section's) for swipes. */
export function watchSwipes(doc: Document, options: SwipeOptions): void {
  const { container } = options;
  const isBook = doc !== document;
  if (isBook) documents.add(doc);
  let start: { x: number; y: number } | null = null;
  let last = { x: 0, y: 0 };

  const paged = (): boolean =>
    container.dataset.scrollMode !== 'continuous' && Number(container.dataset.zoom ?? 100) <= 100;

  /** Foliate pans the page with its own touch handlers; the reader decides alone, so they must not see these. */
  const claims = (e: TouchEvent): boolean => isBook || container.contains(e.target as Node | null);

  const onStart = (e: TouchEvent): void => {
    const target = e.target as Element | null;
    const ok =
      paged() &&
      e.touches.length === 1 &&
      !selectionActive() &&
      !(target instanceof Element && target.closest(INTERACTIVE));
    start = ok ? { x: e.touches[0].clientX, y: e.touches[0].clientY } : null;
    last = start ?? last;
    if (claims(e)) e.stopPropagation();
  };
  const onMove = (e: TouchEvent): void => {
    if (e.touches.length > 1) start = null;
    if (claims(e)) e.stopPropagation();
    if (!start) return;
    last = { x: e.touches[0].clientX, y: e.touches[0].clientY };
    // A book section would otherwise scroll under the finger.
    if (isBook && e.cancelable && !selectionActive()) e.preventDefault();
  };
  const onEnd = (e: TouchEvent): void => {
    if (claims(e)) e.stopPropagation();
    const from = start;
    start = null;
    if (!from || selectionActive()) return;
    const dx = last.x - from.x;
    const dy = last.y - from.y;
    const travel = Math.abs(dx) >= Math.abs(dy) ? dx : dy;
    if (Math.abs(travel) < TURN_PX) return;
    if (travel < 0) options.next();
    else options.prev();
  };
  const win: EventTarget = doc.defaultView ?? doc;
  // Capture on the window: runs before foliate's listeners on the document.
  const on = (type: string, fn: (e: TouchEvent) => void) =>
    win.addEventListener(type, fn as EventListener, { capture: true, passive: false });
  on('touchstart', onStart);
  on('touchmove', onMove);
  on('touchend', onEnd);
  on('touchcancel', () => (start = null));
}
