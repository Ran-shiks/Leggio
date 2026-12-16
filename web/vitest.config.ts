import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: { include: ['reader/src/**/*.test.ts', 'library/src/**/*.test.ts', 'shared/**/*.test.ts'] },
});
