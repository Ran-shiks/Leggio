/**
 * Removes references to remote resources from book pages and stylesheets before the browser sees them.
 * The Content Security Policy already forbids loading them; this keeps the request from being attempted at all.
 */
const REMOTE = /^\s*(?:https?:|ftp:|\/\/)/i;
const RESOURCE_ATTRIBUTES: Array<[string, string]> = [
  ['[src]', 'src'],
  ['[poster]', 'poster'],
  ['[srcset]', 'srcset'],
  ['object[data]', 'data'],
  ['link[href]', 'href'],
  ['image[href], use[href]', 'href'],
];

export function stripRemoteCss(css: string): string {
  return css
    .replace(/url\(\s*(['"]?)\s*(?:https?:|\/\/)[^)]*\)/gi, 'url()')
    .replace(/@import\s+(?:url\()?\s*['"]?\s*(?:https?:|\/\/)[^;]*;?/gi, '');
}

export function stripRemoteMarkup(source: string, mimeType: string): string {
  const doc = new DOMParser().parseFromString(source, mimeType as DOMParserSupportedType);
  for (const [selector, attribute] of RESOURCE_ATTRIBUTES) {
    for (const el of doc.querySelectorAll(selector)) {
      const value = el.getAttribute(attribute) ?? '';
      if (REMOTE.test(value) || (attribute === 'srcset' && /(?:^|,)\s*(?:https?:|\/\/)/i.test(value))) {
        el.removeAttribute(attribute);
      }
    }
  }
  for (const el of doc.querySelectorAll('style')) el.textContent = stripRemoteCss(el.textContent ?? '');
  for (const el of doc.querySelectorAll('[style]')) {
    el.setAttribute('style', stripRemoteCss(el.getAttribute('style') ?? ''));
  }
  return mimeType.includes('html') && !mimeType.includes('xhtml')
    ? '<!DOCTYPE html>' + doc.documentElement.outerHTML
    : new XMLSerializer().serializeToString(doc);
}

/** Handler for foliate's `data` event on `book.transformTarget`. */
export function sanitizeBookData(detail: { data: unknown; type: string }): void {
  const { type } = detail;
  if (type === 'text/css') {
    detail.data = Promise.resolve(detail.data).then((d) => (typeof d === 'string' ? stripRemoteCss(d) : d));
  } else if (['application/xhtml+xml', 'text/html', 'image/svg+xml'].includes(type)) {
    detail.data = Promise.resolve(detail.data).then((d) =>
      typeof d === 'string' ? stripRemoteMarkup(d, type) : d,
    );
  }
}
