import type { ReaderSettings } from '../host/Host';
import { t, type MessageKey } from '../i18n';
import { el, makePanel, type Panel } from '../panels/dom';
import type { SettingsController } from './SettingsController';
import { READING_WIDTHS, type ReadingWidthControl } from './readingWidth';

export interface PanelExtras {
  /** PC only: the reading width radios. */
  readingWidth?: ReadingWidthControl;
  /** PDF: fit the page to the column width or to the whole viewport; resolves to the zoom to save. */
  fit?: (mode: 'width' | 'page') => Promise<number>;
}

/** The reading settings panel (the design notes, "Reading settings"). EPUB-only and PDF-only rows follow the format. */
export function createSettingsPanel(
  settings: SettingsController,
  isPdf: boolean,
  extras: PanelExtras = {},
): Panel {
  const panel = makePanel('settings-panel', t('settings.title'), t('settings.close'));
  const refreshers: Array<() => void> = [];

  const row = (label: MessageKey, ...controls: HTMLElement[]): void => {
    const r = el('div');
    r.className = 'setting-row';
    r.append(el('span', undefined, t(label)), ...controls);
    panel.body.append(r);
  };

  function choice<K extends 'theme' | 'fontFamily' | 'margins' | 'scrollMode'>(
    key: K,
    values: Array<[ReaderSettings[K], string, MessageKey]>,
  ): HTMLElement[] {
    return values.map(([value, id, label]) => {
      const b = el('button', id, t(label));
      b.onclick = () => void settings.apply({ [key]: value } as Partial<ReaderSettings>);
      refreshers.push(() => b.setAttribute('aria-pressed', String(settings.get()[key] === value)));
      return b;
    });
  }

  function number(
    key: 'fontSizePercent' | 'lineSpacing' | 'pdfZoomPercent',
    id: string,
    label: MessageKey,
    step: string,
  ): HTMLInputElement {
    const input = el('input', id);
    input.type = 'number';
    input.step = step;
    input.ariaLabel = t(label);
    input.onchange = () => {
      const value = Number(input.value);
      if (Number.isFinite(value) && value > 0) void settings.apply({ [key]: value });
      else input.value = String(settings.get()[key]);
    };
    refreshers.push(() => (input.value = String(settings.get()[key])));
    return input;
  }

  row(
    'settings.theme',
    ...choice('theme', [
      ['light', 'settings-theme-light', 'settings.theme.light'],
      ['dark', 'settings-theme-dark', 'settings.theme.dark'],
      ['sepia', 'settings-theme-sepia', 'settings.theme.sepia'],
    ]),
  );
  const width = extras.readingWidth;
  if (width) {
    const group = el('div', 'reading-width');
    group.setAttribute('role', 'radiogroup');
    group.ariaLabel = t('settings.readingWidth');
    group.className = 'radio-group';
    for (const id of READING_WIDTHS) {
      const b = el('button', `reading-width-${id}`, t(`settings.readingWidth.${id}`));
      b.setAttribute('role', 'radio');
      b.onclick = () => width.set(id);
      refreshers.push(() => b.setAttribute('aria-checked', String(width.get() === id)));
      group.append(b);
    }
    width.onChange(() => refreshers.forEach((r) => r()));
    row('settings.readingWidth', group);
  }
  if (isPdf) {
    const fit = extras.fit;
    const fits: HTMLElement[] = [];
    if (fit) {
      const button = (id: 'width' | 'page', label: MessageKey): HTMLElement => {
        const b = el('button', id === 'width' ? 'fit-width' : 'fit-page', t(label));
        b.onclick = () => void fit(id).then((zoom) => settings.apply({ pdfZoomPercent: zoom }));
        return b;
      };
      fits.push(button('width', 'settings.fitWidth'), button('page', 'settings.fitPage'));
    }
    row('settings.zoom', number('pdfZoomPercent', 'settings-zoom', 'settings.zoom', '10'), ...fits);
    const crop = el('input', 'settings-crop-margins');
    crop.type = 'checkbox';
    crop.id = 'settings-crop-margins';
    const label = el('label', undefined, t('settings.crop'));
    label.htmlFor = crop.id;
    crop.onchange = () => void settings.apply({ pdfCropMargins: crop.checked });
    refreshers.push(() => (crop.checked = settings.get().pdfCropMargins));
    const r = el('div');
    r.className = 'setting-row';
    r.append(crop, label);
    panel.body.append(r);
  } else {
    row(
      'settings.font',
      ...choice('fontFamily', [
        ['serif', 'settings-font-serif', 'settings.font.serif'],
        ['sans', 'settings-font-sans', 'settings.font.sans'],
      ]),
    );
    row('settings.size', number('fontSizePercent', 'settings-font-size', 'settings.size', '10'));
    row(
      'settings.lineSpacing',
      number('lineSpacing', 'settings-line-spacing', 'settings.lineSpacing', '0.1'),
    );
    row(
      'settings.margins',
      ...choice('margins', [
        ['narrow', 'settings-margins-narrow', 'settings.margins.narrow'],
        ['normal', 'settings-margins-normal', 'settings.margins.normal'],
        ['wide', 'settings-margins-wide', 'settings.margins.wide'],
      ]),
    );
    row(
      'settings.mode',
      ...choice('scrollMode', [
        ['pages', 'settings-mode-pages', 'settings.mode.pages'],
        ['continuous', 'settings-mode-continuous', 'settings.mode.continuous'],
      ]),
    );
  }
  const refresh = (): void => refreshers.forEach((r) => r());
  settings.onChange(refresh);
  refresh();
  return panel;
}
