/**
 * The phone's side of the T4 scenarios: the `/__demo/*` guest control routes (the design notes, "T4 hooks"), an admin
 * API client for what the admin does in the app (shelves, shelf of a book), and the places of sentences in the
 * generated EPUBs. Every helper throws with the status and body of a failed call, so a red run names the route.
 */
import { execFileSync } from 'node:child_process';
import { join } from 'node:path';
import { request as pwRequest, type APIRequestContext } from '@playwright/test';
import { fixturesDir } from './fixtures';
import { DEMO_ORIGIN } from './t3-ports';
import { demo, type PhoneAnnotation } from './t3-demo';

export interface GuestCredentials {
  profileId: string;
  deviceId: string;
  deviceSecret: string;
}
export interface PhoneGuest {
  id: string;
  name: string;
  shelfIds: string[];
  canDownload: boolean;
  canUpload: boolean;
}

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(`${DEMO_ORIGIN}${path}`, {
    method,
    headers: body === undefined ? {} : { 'content-type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`${method} ${path} answered ${res.status}: ${text.slice(0, 200)}`);
  return (text ? JSON.parse(text) : null) as T;
}

export const guests = {
  create: (
    name: string,
    opts: { shelfNames?: string[]; canDownload?: boolean; canUpload?: boolean } = {},
  ): Promise<GuestCredentials> => call('POST', '/__demo/guests', { name, ...opts }),
  list: async (): Promise<PhoneGuest[]> =>
    (await call<{ profiles: PhoneGuest[] }>('GET', '/__demo/phone/guests')).profiles,
  shareExactly: (profileId: string, shelfNames: string[]) =>
    call('PUT', `/__demo/phone/guests/${profileId}/shelves`, { shelfNames }),
  saveAnnotation: (profileId: string, a: PhoneAnnotation) =>
    call('PUT', `/__demo/guest/${profileId}/annotation`, a),
};

/** What the admin does in the app: an approved admin device with a real session (cookie jar of its own). */
export async function adminApi(code: string): Promise<APIRequestContext> {
  const device = await demo.trustedDevice('Phone helper');
  const api = await pwRequest.newContext({ baseURL: DEMO_ORIGIN });
  const res = await api.post('/api/v1/auth/join', {
    data: { code, deviceId: device.deviceId, deviceSecret: device.deviceSecret },
  });
  if (!res.ok()) throw new Error(`admin helper could not join: ${res.status()} ${await res.text()}`);
  return api;
}

export async function okJson<T>(res: Awaited<ReturnType<APIRequestContext['get']>>): Promise<T> {
  if (!res.ok())
    throw new Error(`${res.url()} answered ${res.status()}: ${(await res.text()).slice(0, 200)}`);
  return (await res.json()) as T;
}

// --- where a sentence lies in a generated EPUB (chapters c1.xhtml, c2.xhtml ...; body = h1 then paragraphs) ---

export interface QuotePlace {
  cfiStart: string;
  from: number;
  chapter: string;
  progression: number;
  suffix: string;
  prefix: string;
}

function chapterBodies(file: string): string[][] {
  const path = join(fixturesDir, file);
  const names = execFileSync('unzip', ['-Z1', path], { encoding: 'utf8' })
    .split('\n')
    .filter((n) => /^OEBPS\/c\d+\.xhtml$/.test(n))
    .sort((a, b) => parseInt(a.replace(/\D/g, ''), 10) - parseInt(b.replace(/\D/g, ''), 10));
  return names.map((n) => {
    const xhtml = execFileSync('unzip', ['-p', path, n], { encoding: 'utf8', maxBuffer: 1 << 26 });
    const body = xhtml.match(/<body>([\s\S]*)<\/body>/)![1];
    return [...body.matchAll(/<(h1|p)>([\s\S]*?)<\/\1>/g)].map((m) => m[2]);
  });
}

/** The first `count` words of paragraph `index` (0-based among the paragraphs) of chapter `chapter` (1-based). */
export function wordsAt(file: string, chapter: number, index: number, count: number): string {
  return chapterBodies(file)[chapter - 1][index + 1].split(' ').slice(0, count).join(' ');
}

/** Finds `quote` in the book; throws a message that names the missing fixture text (see T4-questions Q9). */
export function placeOf(file: string, quote: string): QuotePlace {
  const chapters = chapterBodies(file);
  for (let ch = 0; ch < chapters.length; ch++) {
    const children = chapters[ch];
    for (let c = 0; c < children.length; c++) {
      const from = children[c].indexOf(quote);
      if (from < 0) continue;
      return {
        cfiStart: `/6/${(ch + 1) * 2}!/4/${(c + 1) * 2}`,
        from,
        chapter: `Chapter ${ch + 1}`,
        progression: (ch + c / children.length) / chapters.length,
        prefix: children[c].slice(Math.max(0, from - 20), from),
        suffix: children[c].slice(from + quote.length, from + quote.length + 20),
      };
    }
  }
  throw new Error(
    `${file} does not contain the sentence "${quote}": the fixture lacks it (the design notes Q9)`,
  );
}

export function rangeAt(file: string, quote: string) {
  const p = placeOf(file, quote);
  return {
    locator: {
      v: 1,
      kind: 'range',
      epub: { cfi: `epubcfi(${p.cfiStart},/1:${p.from},/1:${p.from + quote.length})` },
      pdf: null,
      progression: p.progression,
      chapter: p.chapter,
      quote: { exact: quote, prefix: p.prefix, suffix: p.suffix },
    },
    place: p,
  };
}
