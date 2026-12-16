/** Backgrounds shared by the T3 web stories. */
import { expect } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { enterAsAdmin, openBookInBrowser, t3 } from '../support/t3-browser';
import { Given } from '../support/world';

/** The demo server runs on its fixed code (482913); the story's own code only matters to the @server scenarios. */
async function serverIsRunning(world: Parameters<typeof t3>[0]): Promise<void> {
  const state = await demo.reset();
  expect(state.code, 'the demo server must show a 6-digit code').toMatch(/^\d{6}$/);
  t3(world).code = state.code;
}

Given('the server is running', async ({ world }) => serverIsRunning(world));

Given('the server is running with the access code {string}', async ({ world }, _code: string) => {
  void _code;
  await serverIsRunning(world);
});

Given('a browser is connected as the admin', async ({ world }) => enterAsAdmin(world, 'Laptop'));

Given('{string} is connected as the admin', async ({ world }, label: string) => enterAsAdmin(world, label));

Given(
  '{string} is open on the phone and in a browser connected as the admin',
  async ({ world }, title: string) => {
    await enterAsAdmin(world, 'Laptop');
    await openBookInBrowser(world, title);
  },
);

Given('{string} is open in a browser connected as the admin', async ({ world }, title: string) => {
  await enterAsAdmin(world, 'Laptop');
  await openBookInBrowser(world, title);
});
