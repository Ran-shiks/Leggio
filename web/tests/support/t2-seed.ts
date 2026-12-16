/**
 * Seeds annotations and colour names into the reader before it boots. World (T1, locked) only seeds books and
 * states, so this installs, on the page, a `window.__leggioSeed` accessor that adds `annotations` and `colors`
 * to whatever World.open() assigns afterwards.
 */
import type { Annotation, Locator } from '../../reader/src/host/Host';
import type { World } from './world';

const DEFAULT_COLOURS: Record<number, string> = {
  1: 'Yellow',
  2: 'Green',
  3: 'Blue',
  4: 'Pink',
  5: 'Orange',
};

interface Pending {
  annotations: Annotation[];
  colors: Record<number, string>;
  nextId: number;
}

const pendingByWorld = new WeakMap<World, Pending>();

function pending(world: World): Pending {
  let p = pendingByWorld.get(world);
  if (!p) {
    p = { annotations: [], colors: { ...DEFAULT_COLOURS }, nextId: 1 };
    pendingByWorld.set(world, p);
  }
  return p;
}

/** (Re)installs the seed accessor with everything pending so far; the last registered script wins. */
async function install(world: World): Promise<void> {
  const { annotations, colors } = pending(world);
  await world.page.addInitScript(
    (extra) => {
      let value: unknown;
      Object.defineProperty(window, '__leggioSeed', {
        configurable: true,
        get: () => value,
        set: (s: object) => {
          value = { ...s, ...extra };
        },
      });
    },
    { annotations, colors },
  );
}

type NewAnnotation = Omit<Annotation, 'id' | 'createdAt' | 'updatedAt' | 'deletedAt'>;

export async function seedAnnotation(world: World, a: NewAnnotation): Promise<Annotation> {
  const p = pending(world);
  const annotation: Annotation = {
    ...a,
    id: `seed-${p.nextId++}`,
    createdAt: 1_700_000_000_000,
    updatedAt: 1_700_000_000_000,
    deletedAt: null,
  };
  p.annotations.push(annotation);
  await install(world);
  return annotation;
}

export async function replaceSeededAnnotation(world: World, id: string, patch: Partial<Annotation>) {
  const p = pending(world);
  p.annotations = p.annotations.map((a) => (a.id === id ? { ...a, ...patch } : a));
  await install(world);
}

export async function seedColour(world: World, colour: number, name: string): Promise<void> {
  pending(world).colors[colour] = name;
  await install(world);
}

export function seededAnnotations(world: World): Annotation[] {
  return pending(world).annotations;
}

/** Real CFIs into dracula.epub (spine item n is /6/2n; body is /4, its k-th child element /2k). */
interface QuotePlace {
  cfiStart: string;
  chapter: string;
  progression: number;
  suffix: string;
}
const PLACES: Record<string, QuotePlace> = {
  'The castle is a veritable prison': {
    cfiStart: '/6/6!/4/14',
    chapter: 'Chapter 3',
    progression: 0.18,
    suffix: ', and I am its only guest. ',
  },
  'I am the last of my race': {
    cfiStart: '/6/4!/4/12',
    chapter: 'Chapter 2',
    progression: 0.11,
    suffix: ', he whispered. ',
  },
  'Listen to them': {
    cfiStart: '/6/4!/4/6',
    chapter: 'Chapter 2',
    progression: 0.07,
    suffix: ', the children of the night, ',
  },
};

export function rangeLocator(quote: string, opts: { cfiStart?: string; from?: number } = {}): Locator {
  const place = PLACES[quote];
  const from = opts.from ?? 0;
  return {
    v: 1,
    kind: 'range',
    epub: { cfi: `epubcfi(${opts.cfiStart ?? place.cfiStart},/1:${from},/1:${from + quote.length})` },
    pdf: null,
    progression: place.progression,
    chapter: place.chapter,
    quote: { exact: quote, prefix: '', suffix: place.suffix },
  };
}

export function bookmarkLocator(progression: number): Locator {
  return {
    v: 1,
    kind: 'position',
    epub: { cfi: 'epubcfi(/6/12!/4/2/1:0)' },
    pdf: null,
    progression,
    chapter: 'Chapter 6',
  };
}

export function pdfBookmarkLocator(page: number, pages: number): Locator {
  return { v: 1, kind: 'position', epub: null, pdf: { page }, progression: (page - 1) / pages };
}
