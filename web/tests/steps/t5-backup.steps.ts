/** US-5.04 (web): back up and restore from the server settings page of the browser. */
import { readFileSync } from 'node:fs';
import { expect, type Download } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { enterAsAdmin, t3 } from '../support/t3-browser';
import { demoT5, waitFor } from '../support/t5-support';
import { Given, Then, When } from '../support/world';

const WARNING = 'Everything currently in Leggio will be replaced. Continue?';

interface Saved {
  download?: Download;
  path?: string;
  titlesBefore?: string[];
}
const saved = new WeakMap<object, Saved>();
const mine = (world: object): Saved => saved.get(world) ?? saved.set(world, {}).get(world)!;

Given('a browser is connected as the admin', async ({ world }) => {
  const state = await demo.reset();
  expect(state.code, 'the demo server must show a 6-digit code').toMatch(/^\d{6}$/);
  t3(world).code = state.code;
  await demoT5.setReachable(true);
  await enterAsAdmin(world, 'Laptop');
  await world.page.goto('/#/server');
  await expect(world.page.getByTestId('backup-panel')).toBeVisible();
});

When('I click {string}', async ({ world }, label: string) => {
  expect(label).toBe('Download backup');
  mine(world).titlesBefore = (await demo.library()).map((b) => b.title).sort();
  const download = world.page.waitForEvent('download');
  await world.page.getByTestId('backup-download').click();
  mine(world).download = await download;
});

Then('the browser saves a Leggio backup .zip', async ({ world }) => {
  const s = mine(world);
  expect(s.download!.suggestedFilename()).toMatch(/^leggio-backup-\d{4}-\d{2}-\d{2}\.zip$/);
  s.path = await s.download!.path();
  const bytes = readFileSync(s.path);
  expect(bytes.subarray(0, 4).toString('latin1'), 'a zip starts with PK\\3\\4').toBe('PK\x03\x04');
  const nameLength = bytes.readUInt16LE(26);
  expect(bytes.subarray(30, 30 + nameLength).toString('utf8'), 'the first entry').toBe('manifest.json');
});

When('I upload that backup in {string} and confirm', async ({ world }, section: string) => {
  expect(section).toBe('Restore');
  const page = world.page;
  await page.getByTestId('restore-input').setInputFiles(mine(world).path!);
  await expect(page.getByTestId('restore-warning')).toContainText(WARNING);
  await page.getByTestId('restore-confirm').click();
});

Then('the data is restored and the server restarts', async ({ world }) => {
  const status = world.page.getByTestId('restore-status');
  await expect(status).toHaveAttribute('data-state', 'done', waitFor(30));
  await expect(status).toContainText('Backup restored. The server is restarting');
  // The restart ends every session: the browser must enter again (the demo keeps the code and the approved device).
  await expect
    .poll(async () => (await world.page.request.get('/api/v1/me')).status(), waitFor(30))
    .not.toBe(200);
  await expect
    .poll(async () => (await demo.library().catch(() => [])).map((b) => b.title).sort(), waitFor(30))
    .toEqual(mine(world).titlesBefore);
});
