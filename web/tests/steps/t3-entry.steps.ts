/** US-3.03 (entry page) and US-3.05 (device list) in the browser. */
import { expect } from '@playwright/test';
import { demo } from '../support/t3-demo';
import { openBookInBrowser, t3 } from '../support/t3-browser';
import { Given, Then } from '../support/world';
import { When } from '../support/t2-when';

// --- US-3.03 ---

When('I open the server address in a browser that was never approved', async ({ world }) => {
  await world.page.goto('/');
  await expect(world.page).toHaveURL(/#\/enter/);
});

When('I open the server address in a browser that was approved before', async ({ world }) => {
  const device = await demo.trustedDevice('Laptop');
  await world.page.addInitScript(
    ([id, secret]) => {
      localStorage.setItem('leggio.deviceId', id);
      localStorage.setItem('leggio.deviceSecret', secret);
    },
    [device.deviceId, device.deviceSecret],
  );
  await world.page.goto('/');
  await expect(world.page).toHaveURL(/#\/enter/);
});

Then('I see a field for the 6-digit code', async ({ world }) => {
  const field = world.page.getByTestId('enter-code');
  await expect(field).toBeVisible();
  await expect(field).toHaveAttribute('maxlength', '6');
  await expect(field).toHaveAttribute('inputmode', 'numeric');
});

Then('I see a field for my name', async ({ world }) => {
  await expect(world.page.getByTestId('enter-name')).toBeVisible();
});

Then('I see no field for my name', async ({ world }) => {
  await expect(world.page.getByTestId('enter-code')).toBeVisible();
  await expect(world.page.getByTestId('enter-name')).toHaveCount(0);
});

// --- US-3.05 ---

Given('the devices {string} and {string} are approved as admin', async ({ world }, a: string, b: string) => {
  const s = t3(world);
  for (const label of [a, b]) {
    const d = await demo.trustedDevice(label);
    s.devices.set(label, { id: d.deviceId, secret: d.deviceSecret });
  }
});

When('I open {string} in the browser', async ({ world }, what: string) => {
  if (what === 'Devices') {
    await world.page.goto('/#/');
    await world.page.getByTestId('nav-devices').click();
    await expect(world.page.getByTestId('devices-list')).toBeVisible();
  } else {
    await openBookInBrowser(world, what);
  }
});

Then('I see {string} and {string}', async ({ world }, a: string, b: string) => {
  const s = t3(world);
  for (const label of [a, b]) {
    const row = world.page.getByTestId(`device-row-${s.devices.get(label)!.id}`);
    await expect(row).toBeVisible();
    await expect(row).toContainText(label);
    await expect(row).toContainText(/admin|owner/i);
    // Laptop is the browser looking at the list; Office PC never entered.
    await expect(row).toHaveAttribute('data-connected', label === 'Laptop' ? 'true' : 'false');
  }
});
