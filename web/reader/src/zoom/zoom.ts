/** US-1.17: zoom of the page (PDF zoom, EPUB text size) shared by the buttons, the pinch and the settings panel. */
import type { SettingsController } from '../settings/SettingsController';

/** One tap on a zoom button: the same step as the settings field. */
export const ZOOM_STEP = 10;
const RANGE = { pdf: [50, 400], epub: [50, 300] } as const;

export interface Zoom {
  /** Current value in percent. */
  get(): number;
  /** Clamps to the range, rounds to a step and applies it (saved like the settings panel does). */
  set(percent: number): Promise<void>;
  /** One step bigger (+1) or smaller (-1). */
  step(direction: 1 | -1): Promise<void>;
  clamp(percent: number): number;
}

export function createZoom(settings: SettingsController, isPdf: boolean): Zoom {
  const key = isPdf ? 'pdfZoomPercent' : 'fontSizePercent';
  const [min, max] = isPdf ? RANGE.pdf : RANGE.epub;
  const clamp = (percent: number) => Math.min(max, Math.max(min, percent));
  const get = () => settings.get()[key];
  const set = async (percent: number) => {
    const value = clamp(Math.round(percent / ZOOM_STEP) * ZOOM_STEP);
    if (value !== get()) await settings.apply({ [key]: value });
  };
  return { get, set, clamp, step: (direction) => set(clamp(get() + direction * ZOOM_STEP)) };
}
