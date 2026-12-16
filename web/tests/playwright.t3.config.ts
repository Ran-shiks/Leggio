import { defineConfig, devices } from '@playwright/test';
import { defineBddConfig } from 'playwright-bdd';
import { DEMO_ORIGIN, DEMO_PORT } from './support/t3-ports';

const testDir = defineBddConfig({
  outputDir: '.features-gen/t3',
  featuresRoot: '../../features',
  features: ['../../features/T3/*.feature'],
  steps: ['steps/t3-*.ts', 'support/world.ts'],
  tags: '@T3 and @web and @approved and not @manual',
});

/**
 * T3 browser scenarios against the real Kotlin server in demo mode (the design notes, "T3 hooks").
 * `port` instead of `url`: while routes are still TODO every URL answers 500, which Playwright would not accept as ready.
 * Build the pages first (`npm run build:all` in web/); `npm run test:t3` does it.
 */
export default defineConfig({
  testDir,
  globalSetup: './support/t3-global-setup.ts',
  reporter: [['list']],
  timeout: 60_000,
  expect: { timeout: 5_000 },
  workers: 1,
  use: { baseURL: DEMO_ORIGIN, ...devices['Desktop Chrome'], acceptDownloads: true },
  webServer: {
    command: 'scripts/demo-server.sh --no-build',
    cwd: '../..',
    port: DEMO_PORT,
    reuseExistingServer: true,
    timeout: 240_000,
  },
});
