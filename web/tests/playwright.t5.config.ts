import { defineConfig, devices } from '@playwright/test';
import { defineBddConfig } from 'playwright-bdd';
import { DEMO_ORIGIN, DEMO_PORT } from './support/t3-ports';

const testDir = defineBddConfig({
  outputDir: '.features-gen/t5',
  featuresRoot: '../../features',
  features: ['../../features/T5/*.feature'],
  steps: ['steps/t5-*.ts', 'support/world.ts'],
  tags: '@T5 and @web and @approved and not @manual',
});

/**
 * T5 browser scenarios (offline queue, backup and restore, languages) against the real Kotlin server in demo mode
 * (the design notes, "T5 hooks"). Same set-up as T3/T4; the steps only reuse support helpers, never other stages' step files.
 * Build the pages first (`npm run build:all` in web/); `npm run test:t5` does it.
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
