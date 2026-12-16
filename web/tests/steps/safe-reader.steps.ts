import { expect } from '@playwright/test';
import { fixtureById } from '../support/fixtures';
import { Given, Then, When } from '../support/world';

/** Title the hostile fixture's script tries to set (see features/fixtures/README.md). */
const HIJACKED_TITLE = 'HACKED';

Given('an EPUB whose chapter contains a script that changes the page title', async ({ world }) => {
  world.book = fixtureById('with-script');
});

Given('an EPUB whose chapter contains an image from {string}', async ({ world }, url: string) => {
  world.book = fixtureById('remote-image');
  // Answer any attempt locally so the test never touches the internet; the attempt itself is recorded.
  await world.page
    .context()
    .route(url.replace(/^https?:\/\/([^/]+).*$/, '**://$1/**'), (route) => route.abort());
});

Given('an EPUB that embeds a font obfuscated with the IDPF algorithm', async ({ world }) => {
  world.book = fixtureById('obfuscated-font');
});

When('I open the chapter', async ({ world }) => {
  await world.open(world.book!);
  await world.waitUntilShown();
});

When('I open the chapter that uses the font', async ({ world }) => {
  await world.open(world.book!);
  await world.waitUntilShown();
});

Then('the page title is unchanged', async ({ world }) => {
  // Give a (wrongly) executed script time to run.
  await world.page.waitForTimeout(1000);
  expect(await world.page.title()).toBe(world.initialTitle);
  for (const frame of world.page.frames()) expect(await frame.title()).not.toBe(HIJACKED_TITLE);
});

Then('the reader reports a blocked script in its console', async ({ world }) => {
  await expect
    .poll(() => world.consoleMessages.some((m) => /Content Security Policy|Refused to execute/i.test(m)))
    .toBe(true);
});

Then('the reader makes no request to {string}', async ({ world }, host: string) => {
  await world.page.waitForTimeout(1500);
  expect(world.requestUrls.filter((u) => new URL(u).hostname.endsWith(host))).toEqual([]);
});

Then('the text is drawn with the embedded font', async ({ world }) => {
  // Some frame (the book's iframe) must use, for its text, a font family backed by a loaded FontFace.
  const drawnWithEmbedded = async () => {
    for (const frame of world.page.frames()) {
      const ok = await frame
        .evaluate(() => {
          const faces = [...document.fonts].filter((f) => f.status === 'loaded');
          const text = [...document.querySelectorAll('p, h1, h2, span, div')].find((e) =>
            e.textContent?.trim(),
          );
          if (!text || faces.length === 0) return false;
          const family = getComputedStyle(text).fontFamily.split(',')[0].replace(/["']/g, '').trim();
          return faces.some((f) => f.family.replace(/["']/g, '').trim() === family);
        })
        .catch(() => false);
      if (ok) return true;
    }
    return false;
  };
  await expect.poll(drawnWithEmbedded).toBe(true);
});
