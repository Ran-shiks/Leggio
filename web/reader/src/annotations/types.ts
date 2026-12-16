import type { Annotation, Locator, ReaderSettings } from '../host/Host';

/** Outline of the highlight being edited in the margin notes view. */
export const editingOutline = (): string =>
  `2px solid ${getComputedStyle(document.documentElement).getPropertyValue('--color-primary').trim()}`;

/** The five highlight colours come from the design tokens (`--highlight-N`); the profile only names them (DESIGN.md, `color_label`). */
export function colourOf(colour: number): string {
  const value = getComputedStyle(document.documentElement).getPropertyValue(`--highlight-${colour}`).trim();
  return value || 'currentColor';
}

const HIGHLIGHT_OPACITY_OF_GUEST = 0.2;

/** Look of one highlight piece; colours and opacities come from the tokens (CSS variables of the page). */
export function highlightCss(colour: number | null, readOnly: boolean): string {
  const root = document.documentElement;
  const style = getComputedStyle(root);
  const theme = root.dataset.readingTheme ?? 'light';
  const background = style.getPropertyValue(`--highlight-${colour ?? 1}`).trim();
  const own = style.getPropertyValue(`--highlight-opacity-${theme}`).trim() || '0.45';
  const blend = theme === 'dark' ? 'normal' : 'multiply';
  return `background:${background};opacity:${readOnly ? HIGHLIGHT_OPACITY_OF_GUEST : own};mix-blend-mode:${blend};`;
}

export interface Box {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

/** A selection the user made in the book, already turned into a locator (DESIGN.md "Formato del locator"). */
export interface SelectionInfo {
  locator: Locator;
  quote: string;
  /** Where the selection ends, in page (viewport) coordinates. */
  box: Box;
  clear(): void;
}

export interface RenderedHighlight {
  id: string;
  colour: number;
  text: string;
}

/** What the annotation feature needs from a book reader (EPUB or PDF). */
export interface AnnotationSurface {
  /** False for a PDF page without a text layer: no selection, no highlights. */
  textAvailable(): boolean;
  onSelection(listener: (selection: SelectionInfo | null) => void): void;
  /** A drawn highlight was tapped. */
  onHighlightTap(listener: (id: string, box: Box) => void): void;
  /** The page, layout or zoom changed: things drawn next to the text must be placed again. */
  onRelayout(listener: () => void): void;
  /** Redraws the highlights of the list that can be anchored on what is shown. */
  setHighlights(list: Annotation[], colours: Record<number, string>): void;
  /** Where the highlight is anchored now, or null when its text cannot be found. */
  resolve(annotation: Annotation): Promise<Locator | null>;
  /** Highlights drawn on the page(s) shown, text read back from the DOM range. */
  highlights(): RenderedHighlight[];
  /** Box in page coordinates of the first drawn line of a highlight, if it is on the page shown. */
  anchorBox(id: string): Box | null;
  /** Current reading position (kind `position`), for bookmarks. */
  currentPosition(): Locator | null;
  /** Is this position on the page shown? */
  isOnPage(locator: Locator): boolean;
  jumpTo(locator: Locator): Promise<void>;
  /** Draws an outline round one highlight (the one whose note is being written in the margin), or none. */
  outline(id: string | null): void;
  /** Layout part of the reading settings, applied to the book (the settings panel owns the rest). */
  applyLayout(settings: ReaderSettings): void;
}
