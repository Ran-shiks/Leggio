import { defineConfig } from 'vite';

// Served by the phone's server at `/`; the reader is served next to it at `/reader/`.
// `npm run dev -w library` proxies the API to a running demo server (LEGGIO_SERVER, default http://localhost:18080).
const server = process.env.LEGGIO_SERVER ?? 'http://localhost:18080';

export default defineConfig({
  base: '/',
  publicDir: '../shared/icons',
  build: { outDir: 'dist', target: 'es2022' },
  server: {
    port: 5174,
    proxy: {
      '/api': { target: server, ws: true },
      '/reader': server,
    },
  },
});
