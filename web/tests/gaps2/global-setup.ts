import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fixturesDir } from '../support/fixtures';
import t3GlobalSetup from '../support/t3-global-setup';

/** The T1-T3 books plus `wrapped-lines.pdf` and `semicolon-authors.epub` of make_fixtures_ui.py. */
export default function gaps2GlobalSetup(): void {
  t3GlobalSetup();
  if (!['wrapped-lines.pdf', 'semicolon-authors.epub'].every((n) => existsSync(join(fixturesDir, n))))
    execFileSync('python3', [join(dirname(fixturesDir), 'make_fixtures_ui.py')], { stdio: 'inherit' });
}
