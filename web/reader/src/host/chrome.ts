/**
 * Tells the Android app shell the reading theme and title when they change (internal callback, not a host message;
 * see the design notes "Feedback 3"). A no-op outside the Android WebView.
 */
export function notifyChrome(): void {
  const bridge = (
    window as unknown as { AndroidBridge?: { leggioChrome?: (theme: string, title: string) => void } }
  ).AndroidBridge;
  if (!bridge?.leggioChrome) return;
  const theme = document.documentElement.dataset.readingTheme ?? '';
  const title = document.querySelector('[data-testid="book-title"]')?.textContent ?? '';
  bridge.leggioChrome(theme, title);
}
