import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { allFixtureFiles, LARGE_FILE } from './fixtures';

const repoRoot = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const generated = join(repoRoot, 'features', 'fixtures', 'generated');
const script = join(repoRoot, 'features', 'fixtures', 'make_fixtures.py');

function generate(args: string[]): void {
  execFileSync('python3', [script, ...args], { stdio: 'inherit', cwd: repoRoot });
}

/** Makes sure the generated test books exist; the 250 MB PDF only when missing. */
export default function globalSetup(): void {
  const missing = (names: string[]) => names.filter((n) => !existsSync(join(generated, n)));
  if (missing(allFixtureFiles().filter((n) => n !== LARGE_FILE)).length > 0) generate([]);
  if (missing([LARGE_FILE]).length > 0) generate(['--large']);
}
