import { defineConfig } from 'vite';

export default defineConfig({
  base: './',
  build: { outDir: 'dist', target: 'es2022' },
  optimizeDeps: { include: ['pdfjs-dist'] },
  worker: { format: 'es' },
});
