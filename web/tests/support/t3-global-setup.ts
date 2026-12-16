import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { allFixtureFiles, fixturesDir, LARGE_FILE } from './fixtures';

const T3_FILES = ['middlemarch.epub', 'calculus.pdf', 'scan_0042.pdf'];
const fixturesRoot = dirname(fixturesDir);

function run(script: string): void {
  execFileSync('python3', [join(fixturesRoot, script)], { stdio: 'inherit' });
}

/** The T1/T2 books (not the 250 MB one) plus the T3 extras from features/fixtures/make_fixtures_t3.py. */
export default function t3GlobalSetup(): void {
  const missing = (names: string[]) => names.filter((n) => !existsSync(join(fixturesDir, n)));
  if (missing(allFixtureFiles().filter((n) => n !== LARGE_FILE)).length > 0) run('make_fixtures.py');
  if (missing(T3_FILES).length > 0) run('make_fixtures_t3.py');
}
