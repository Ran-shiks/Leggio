import type { Annotation } from '../host/Host';

/** One guest whose notes the admin can show on the open book (`GET /books/{id}/overlays`). */
export interface OverlayGuest {
  profileId: string;
  name: string;
  shown: boolean;
}

/**
 * "Show notes of ..." (US-4.06), admin only. Keeps the choice per book on the server
 * (`GET|PUT /books/{id}/overlays`); the annotations panel draws the toggles and the surfaces draw the
 * guests' annotations read-only and faded. Hooks: the design notes "T4 hooks".
 */
export interface OverlayFeature {
  /** Reads the guests and their `shown` flags from the server. */
  load(): Promise<void>;
  guests(): OverlayGuest[];
  setShown(profileId: string, shown: boolean): Promise<void>;
  isShown(profileId: string): boolean;
  /** An annotation event of another profile arrived (readOnly true): is it to be drawn? */
  onGuestAnnotation(annotation: Annotation): boolean;
  /** Called after the set of shown guests changed (the annotations must be reloaded). */
  onChange(listener: () => void): void;
}

const BASE = '/api/v1';

export function createOverlayFeature(bookId: string): OverlayFeature {
  const path = `${BASE}/books/${encodeURIComponent(bookId)}/overlays`;
  let list: OverlayGuest[] = [];
  const listeners: Array<() => void> = [];
  const isShown = (profileId: string): boolean => list.some((g) => g.profileId === profileId && g.shown);
  return {
    async load() {
      const res = await fetch(path, { credentials: 'same-origin' });
      if (!res.ok) throw new Error(`GET overlays: HTTP ${res.status}`);
      list = ((await res.json()) as { guests: OverlayGuest[] }).guests;
    },
    guests: () => list,
    isShown,
    async setShown(profileId, shown) {
      const ids = new Set(list.filter((g) => g.shown).map((g) => g.profileId));
      if (shown) ids.add(profileId);
      else ids.delete(profileId);
      const res = await fetch(path, {
        method: 'PUT',
        credentials: 'same-origin',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ profileIds: [...ids] }),
      });
      if (!res.ok) throw new Error(`PUT overlays: HTTP ${res.status}`);
      list = list.map((g) => (g.profileId === profileId ? { ...g, shown } : g));
      listeners.forEach((l) => l());
    },
    onGuestAnnotation: (a) =>
      !!a.profileId && a.kind === 'highlight' && a.readOnly === true && isShown(a.profileId),
    onChange: (l) => void listeners.push(l),
  };
}
