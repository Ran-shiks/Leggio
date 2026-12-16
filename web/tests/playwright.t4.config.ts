import { defineConfig, devices } from '@playwright/test';
import { defineBddConfig } from 'playwright-bdd';
import { DEMO_ORIGIN, DEMO_PORT } from './support/t3-ports';

const testDir = defineBddConfig({
  outputDir: '.features-gen/t4',
  featuresRoot: '../../features',
  features: ['../../features/T4/*.feature'],
  steps: ['steps/t4-*.ts', 'support/world.ts'],
  tags: '@T4 and @web and @approved and not @manual',
});

/**
 * T4 browser scenarios (guests) against the real Kotlin server in demo mode (the design notes, "T4 hooks").
 * Same set-up as the T3 config; the steps only reuse T3 support helpers, never T3 step files.
 * Build the pages first (`npm run build:all` in web/); `npm run test:t4` does it.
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
