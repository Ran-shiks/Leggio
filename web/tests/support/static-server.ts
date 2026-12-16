/**
 * Test-only static file server with HTTP Range support.
 * Serves features/fixtures/generated/ and keeps a request log so scenarios can measure the bytes a reader
 * actually requested. Run with `node support/static-server.ts`.
 *   GET    /__health  -> 200
 *   GET    /__log     -> JSON array of { path, range, status, bytesSent }
 *   DELETE /__log     -> clears the log
 */
import { createServer } from 'node:http';
import { createReadStream, statSync } from 'node:fs';
import { dirname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(
  dirname(fileURLToPath(import.meta.url)),
  '..',
  '..',
  '..',
  'features',
  'fixtures',
  'generated',
);
const port = Number(process.env.LEGGIO_FIXTURE_PORT ?? 5180);

interface LogEntry {
  path: string;
  range: string | null;
  status: number;
  bytesSent: number;
}
let log: LogEntry[] = [];

const cors = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'Range',
  'Access-Control-Expose-Headers': 'Content-Range, Accept-Ranges, Content-Length',
  'Cross-Origin-Resource-Policy': 'cross-origin',
};

const types: Record<string, string> = {
  '.epub': 'application/epub+zip',
  '.pdf': 'application/pdf',
};

createServer((req, res) => {
  const url = new URL(req.url ?? '/', 'http://localhost');
  if (req.method === 'OPTIONS') return void res.writeHead(204, cors).end();
  if (url.pathname === '/__health') return void res.writeHead(200, cors).end('ok');
  if (url.pathname === '/__log') {
    if (req.method === 'DELETE') log = [];
    return void res.writeHead(200, { ...cors, 'Content-Type': 'application/json' }).end(JSON.stringify(log));
  }

  const path = decodeURIComponent(url.pathname);
  const file = normalize(join(root, path));
  let size: number;
  try {
    const st = statSync(file);
    if (!file.startsWith(root) || !st.isFile()) throw new Error('not a file');
    size = st.size;
  } catch {
    log.push({ path, range: null, status: 404, bytesSent: 0 });
    return void res.writeHead(404, cors).end('not found');
  }

  const range = req.headers.range ?? null;
  let start = 0;
  let end = size - 1;
  let status = 200;
  const m = range ? /^bytes=(\d*)-(\d*)$/.exec(range) : null;
  if (m) {
    if (m[1] === '' && m[2] !== '') start = Math.max(0, size - Number(m[2]));
    else {
      start = Number(m[1]);
      if (m[2] !== '') end = Math.min(end, Number(m[2]));
    }
    if (start > end || start >= size) {
      log.push({ path, range, status: 416, bytesSent: 0 });
      return void res.writeHead(416, { ...cors, 'Content-Range': `bytes */${size}` }).end();
    }
    status = 206;
  }

  const headers: Record<string, string | number> = {
    ...cors,
    'Accept-Ranges': 'bytes',
    'Content-Type': types[path.slice(path.lastIndexOf('.'))] ?? 'application/octet-stream',
    'Content-Length': end - start + 1,
  };
  if (status === 206) headers['Content-Range'] = `bytes ${start}-${end}/${size}`;
  res.writeHead(status, headers);

  const entry: LogEntry = { path, range, status, bytesSent: 0 };
  log.push(entry);
  if (req.method === 'HEAD') return void res.end();
  const stream = createReadStream(file, { start, end });
  stream.on('data', (chunk) => (entry.bytesSent += chunk.length));
  res.on('close', () => stream.destroy());
  stream.pipe(res);
}).listen(port, () => console.log(`fixture server on ${port}, root ${root}`));
