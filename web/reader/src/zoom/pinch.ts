/** US-1.17: two-finger pinch. Scales the view live (cheap), applies the new zoom once when the fingers lift. */
import type { Zoom } from './zoom';

const distance = (e: TouchEvent): number =>
  Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);

/** Starts watching one document (the reader's own or a book section's) for pinches. */
export function watchPinch(doc: Document, view: HTMLElement, zoom: Zoom): void {
  let from = 0;
  let base = 100;
  let target = 100;

  const onStart = (e: TouchEvent): void => {
    if (e.touches.length !== 2) return;
    from = distance(e) || 1;
    base = zoom.get();
    target = base;
    if (e.cancelable) e.preventDefault();
  };
  const onMove = (e: TouchEvent): void => {
    if (!from || e.touches.length !== 2) return;
    if (e.cancelable) e.preventDefault();
    target = zoom.clamp(base * (distance(e) / from));
    view.style.transform = `scale(${target / base})`;
    view.style.clipPath = 'inset(0)';
  };
  const finish = (apply: boolean): void => {
    if (!from) return;
    from = 0;
    view.style.transform = '';
    view.style.clipPath = '';
    if (apply) void zoom.set(target);
  };
  const win: EventTarget = doc.defaultView ?? doc;
  const on = (type: string, fn: (e: TouchEvent) => void) =>
    win.addEventListener(type, fn as EventListener, { capture: true, passive: false });
  on('touchstart', onStart);
  on('touchmove', onMove);
  // The pinch ends when the first finger lifts; the other finger must not start a swipe (swipe.ts ignores it).
  on('touchend', () => finish(true));
  on('touchcancel', () => finish(false));
}
