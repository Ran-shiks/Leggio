import { defineConfig, devices } from '@playwright/test';
import { defineBddConfig } from 'playwright-bdd';
import { FIXTURE_PORT, READER_ORIGIN, READER_PORT } from './support/ports';

const testDir = defineBddConfig({
  featuresRoot: '../../features',
  features: ['../../features/T1/*.feature', '../../features/T2/*.feature'],
  // T3 steps run with playwright.t3.config.ts (they reuse phrases of T1/T2 with their own definitions).
  steps: ['steps/!(t3-)*.ts', 'support/world.ts'],
  tags: '(@T1 or @T2) and @web and @approved and not @manual',
});

export default defineConfig({
  testDir,
  globalSetup: './support/global-setup.ts',
  reporter: [['list']],
  timeout: 30_000,
  expect: { timeout: 5_000 },
  workers: 1,
  use: { baseURL: READER_ORIGIN, ...devices['Desktop Chrome'] },
  webServer: [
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
  ],
});
