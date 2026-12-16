import { defineConfig, devices } from '@playwright/test';
import { DEMO_ORIGIN, DEMO_PORT } from './support/t3-ports';
import { FIXTURE_PORT, READER_ORIGIN, READER_PORT } from './support/ports';

/**
 * Phone bar colours (docs/design/PHONE-BAR-COLOURS.md): plain Playwright specs in phone-colours/ against the demo server.
 * Build the pages first; `npm run test:phonecolours` does it. Documented in the design notes.
 */
export default defineConfig({
  testDir: 'phone-colours',
  testMatch: '*.spec.ts',
  globalSetup: './phone-colours/global-setup.ts',
  reporter: [['list']],
  timeout: 60_000,
  expect: { timeout: 5_000 },
  workers: 1,
  use: { baseURL: DEMO_ORIGIN, ...devices['Desktop Chrome'] },
  webServer: [
    // Phone layout: the reader with the test host on the Vite dev server, books from the fixture server (as T1).
    {
      command: `npm run dev -w reader -- --port ${READER_PORT} --strictPort`,
      cwd: '..',
      url: READER_ORIGIN,
      reuseExistingServer: true,
      timeout: 60_000,
    },
    {
      command: 'node support/static-server.ts',
      env: { LEGGIO_FIXTURE_PORT: String(FIXTURE_PORT) },
      url: `http://localhost:${FIXTURE_PORT}/__health`,
      reuseExistingServer: true,
      timeout: 30_000,
    },
    {
      command: 'scripts/demo-server.sh --no-build',
      cwd: '../..',
      port: DEMO_PORT,
      reuseExistingServer: true,
      timeout: 240_000,
    },
  ],
});
