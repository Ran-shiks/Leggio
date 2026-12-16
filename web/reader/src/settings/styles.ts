import type { ReaderSettings } from '../host/Host';
import { notifyChrome } from '../host/chrome';

type ThemeName = ReaderSettings['theme'];

/** Page and text colours of a reading theme: the `--reader-*` design tokens (UI.md), read from the page's CSS. */
export function themeColors(name: ThemeName): { background: string; text: string } {
  const style = getComputedStyle(document.documentElement);
  return {
    background: style.getPropertyValue(`--reader-${name}-background`).trim(),
    text: style.getPropertyValue(`--reader-${name}-text`).trim(),
  };
}

const FONTS = {
  serif: 'Georgia, "Times New Roman", serif',
  sans: 'system-ui, Arial, sans-serif',
} as const;

/** Share of the view width left empty on each side of the text. */
export const MARGIN_RATIO = { narrow: 0.04, normal: 0.08, wide: 0.16 } as const;

/** Stylesheet injected in every EPUB section (fonts embedded in the book stay first in the stack). The book's own background stays transparent. */
export function bookCss(s: ReaderSettings, embedded: string[] = []): string {
  const family = [...embedded.map((f) => `"${f.replace(/["']/g, '')}"`), FONTS[s.fontFamily]].join(', ');
  const theme = themeColors(s.theme);
  return `
html { font-size: ${(16 * s.fontSizePercent) / 100}px !important; background: transparent !important; }
body { background: transparent !important; color: ${theme.text} !important; }
body, body * { font-family: ${family} !important; line-height: ${s.lineSpacing} !important; }
body :not(a):not(img):not(svg) { color: ${theme.text} !important; }
body p { font-size: 1em !important; }
`;
}

/** Colours of the reading area itself (also behind a PDF page). */
export function applyTheme(view: HTMLElement, s: ReaderSettings): void {
  const theme = themeColors(s.theme);
  view.style.backgroundColor = theme.background;
  view.style.color = theme.text;
  view.dataset.theme = s.theme;
  document.documentElement.dataset.readingTheme = s.theme;
  notifyChrome();
}
