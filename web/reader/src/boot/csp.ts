/**
 * Content Security Policy of the reader: no scripts but our own, no remote resources.
 * Book pages are blob: documents, so this policy governs them too. It is installed from code (not
 * index.html) because the origin of the book file is known only after the host has answered.
 */
export function installCsp(bookFileUrl: string): void {
  const fileOrigin = new URL(bookFileUrl, location.href).origin;
  const testSocket = new URLSearchParams(location.search).get('host') === 'test' ? ' ws://localhost:*' : '';
  const policy = [
    "default-src 'none'",
    "script-src 'self' 'wasm-unsafe-eval'",
    "style-src 'self' 'unsafe-inline' blob:",
    "img-src 'self' blob: data:",
    "font-src 'self' blob: data:",
    `connect-src 'self' ${fileOrigin} blob: data: ${testSocket}`,
    "worker-src 'self' blob:",
    'frame-src blob: data:',
  ].join('; ');
  const meta = document.createElement('meta');
  meta.httpEquiv = 'Content-Security-Policy';
  meta.content = policy;
  document.head.prepend(meta);
}
