import { defineConfig, devices } from '@playwright/test';
import { DEMO_ORIGIN, DEMO_PORT } from './support/t3-ports';

/**
 * "Browser gaps 2" (docs/design/WEB-GAP-2.md): plain Playwright specs in gaps2/ against the demo server, at 1440x900.
 * Build the pages first; `npm run test:gaps2` does it. Documented in the design notes.
 */
export default defineConfig({
  testDir: 'gaps2',
  testMatch: '*.spec.ts',
  globalSetup: './gaps2/global-setup.ts',
  reporter: [['list']],
  timeout: 60_000,
  expect: { timeout: 5_000 },
  workers: 1,
  use: { baseURL: DEMO_ORIGIN, ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } },
  webServer: {
    command: 'scripts/demo-server.sh --no-build',
    cwd: '../..',
    port: DEMO_PORT,
    reuseExistingServer: true,
    timeout: 240_000,
  },
});
