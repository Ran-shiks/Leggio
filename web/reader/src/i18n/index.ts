import en from './en.json';
import it from './it.json';

export type MessageKey = keyof typeof en;
export type Locale = 'en' | 'it';

const catalogs: Record<Locale, Partial<Record<MessageKey, string>>> = { en, it };

/**
 * The language of the page (US-5.06). Order: `?lang=it|en` in the URL, `localStorage['leggio.lang']`, the first of
 * `navigator.languages` that starts with `it` or `en`, else `en`. Also sets `document.documentElement.lang`.
 */
export function currentLocale(): Locale {
  const pick = (value: string | null | undefined): Locale | null => {
    const v = (value ?? '').toLowerCase();
    return v.startsWith('it') ? 'it' : v.startsWith('en') ? 'en' : null;
  };
  let found = pick(new URLSearchParams(location.search).get('lang'));
  if (!found) {
    try {
      found = pick(localStorage.getItem('leggio.lang'));
    } catch {
      /* storage not available */
    }
  }
  if (!found) {
    for (const language of navigator.languages?.length ? navigator.languages : [navigator.language]) {
      found = pick(language);
      if (found) break;
    }
  }
  const locale = found ?? 'en';
  document.documentElement.lang = locale;
  return locale;
}

/** Looks up a user-facing text (current language, English when the key is missing) and fills `{name}` placeholders. */
export function t(key: MessageKey, params: Record<string, string | number> = {}): string {
  const text = catalogs[currentLocale()][key] ?? en[key];
  return text.replace(/\{(\w+)\}/g, (_, name: string) => String(params[name] ?? ''));
}
