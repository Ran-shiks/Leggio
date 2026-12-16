/** US-3.06 (library in the browser) and US-3.10 (upload from the PC). */
/* eslint-disable no-empty-pattern -- steps that need no fixture still have to destructure one */
import { expect } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { card, chooseShelf, fixtureBytes, openLibrary, t3, waitFor } from '../support/t3-browser';
import { Given, Then } from '../support/world';
import { When } from '../support/t2-when';

// --- US-3.06 ---

Given('the library contains {string}, {string} and {string}', async ({}, a: string, b: string, c: string) => {
  const titles = (await demo.library()).map((x) => x.title);
  for (const title of [a, b, c]) expect(titles, 'the phone library').toContain(title);
});

When('I open the library in the browser', async ({ world }) => openLibrary(world));

Given('the library is open in the browser', async ({ world }) => openLibrary(world));

Then(
  'I see {string}, {string} and {string} with cover, title, author and progress',
  async ({ world }, a: string, b: string, c: string) => {
    for (const title of [a, b, c]) {
      const book = await demo.book(title);
      const bookCard = card(world, book);
      await expect(bookCard).toBeVisible();
      await expect(bookCard.getByTestId('book-title')).toHaveText(book.title);
      await expect(bookCard.getByTestId('book-author')).toHaveText(book.author);
      const cover = bookCard.getByTestId('book-cover');
      await expect(cover).toBeVisible();
      await expect
        .poll(() => cover.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0))
        .toBe(true);
      const progress = bookCard.getByTestId('book-progress');
      if (book.progression === null) await expect(progress).toHaveCount(0);
      else
        await expect(progress).toHaveAttribute('aria-valuenow', String(Math.round(book.progression * 100)));
    }
  },
);

Given(
  'the shelf {string} contains {string} and {string}',
  async ({}, shelfName: string, a: string, b: string) => {
    const shelf = await demo.shelf(shelfName);
    const library = await demo.library();
    for (const title of [a, b]) {
      const book = library.find((x) => x.title === title);
      expect(book?.shelfIds ?? [], `shelves of "${title}"`).toContain(shelf.id);
    }
  },
);

When(
  'I select the shelf {string} and search for {string}',
  async ({ world }, shelfName: string, q: string) => {
    const shelf = await demo.shelf(shelfName);
    // The scenario does not say that the library is open: open it if the page is still blank.
    if (world.page.url() === 'about:blank') await openLibrary(world);
    await chooseShelf(world.page, shelf.name);
    await world.page.getByTestId('library-search').fill(q);
  },
);

Then('the results are {string}', async ({ world }, title: string) => {
  await expect(world.page.getByTestId('library-grid').getByTestId('book-title')).toHaveText([title]);
});

When('I import {string} on the phone', async ({}, fixture: string) => {
  await demo.importFixture(fixture);
});

Then(
  '{string} appears in the browser within {int} seconds',
  async ({ world }, title: string, seconds: number) => {
    // No reload: the page must learn about the new book from library.changed.
    await expect(
      world.page.getByTestId('library-grid').getByTestId('book-title').filter({ hasText: title }),
    ).toBeVisible(waitFor(seconds));
  },
);

// --- US-3.10 ---

Given('the shelf {string} exists', async ({}, name: string) => {
  await demo.shelf(name);
});

When(
  'I drag {string} onto the upload area and choose the shelf {string}',
  async ({ world }, file: string, shelfName: string) => {
    const shelf = await demo.shelf(shelfName);
    t3(world).lastShelf = shelf.id;
    await openLibrary(world);
    await world.page.getByTestId('upload-shelf').selectOption(shelf.id);
    const bytes = fixtureBytes(file).toString('base64');
    await world.page.getByTestId('upload-dropzone').evaluate(
      (zone, { name, b64 }) => {
        const raw = Uint8Array.from(atob(b64), (ch) => ch.charCodeAt(0));
        const data = new DataTransfer();
        data.items.add(new File([raw], name, { type: 'application/pdf' }));
        for (const type of ['dragenter', 'dragover', 'drop'])
          zone.dispatchEvent(new DragEvent(type, { bubbles: true, cancelable: true, dataTransfer: data }));
      },
      { name: file, b64: bytes },
    );
  },
);

Then('{string} appears in the library', async ({ world }, title: string) => {
  await expect(
    world.page.getByTestId('library-grid').getByTestId('book-title').filter({ hasText: title }),
  ).toBeVisible({ timeout: 15_000 });
});

Then('the shelf {string} contains {string}', async ({ world }, shelfName: string, title: string) => {
  const shelf = await demo.shelf(shelfName);
  await chooseShelf(world.page, shelf.name);
  await expect(
    world.page.getByTestId('library-grid').getByTestId('book-title').filter({ hasText: title }),
  ).toBeVisible();
});

Then('the phone shows {string} in the library', async ({}, title: string) => {
  await expect.poll(async () => (await demo.library()).map((b) => b.title)).toContain(title);
});
