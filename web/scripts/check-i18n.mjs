// Every web text exists in English and Italian (US-5.06). Run: npm run check:i18n (from web/).
// Compares reader/src/i18n and library/src/i18n: en.json against it.json (keys, blank values, {placeholders}).
// Lists every problem and exits 1 when there is one.
/* global console, process */
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const catalogs = ['reader', 'library'];

const placeholders = (text) =>
    [...String(text).matchAll(/\{(\w+)\}/g)]
        .map((m) => m[1])
        .sort()
        .join(',');
const load = (name, lang) => JSON.parse(readFileSync(join(root, name, 'src/i18n', `${lang}.json`), 'utf8'));

let problems = 0;
for (const name of catalogs) {
    const en = load(name, 'en');
    const it = load(name, 'it');
    const lines = [];
    for (const key of Object.keys(en)) {
        if (!(key in it)) lines.push(`missing in Italian: ${key}`);
        else if (String(it[key]).trim() === '') lines.push(`empty in Italian: ${key}`);
        else if (placeholders(en[key]) !== placeholders(it[key])) lines.push(`placeholders differ: ${key}`);
    }
    for (const key of Object.keys(it)) if (!(key in en)) lines.push(`missing in English: ${key}`);
    for (const line of lines) console.log(`${name}: ${line}`);
    console.log(
        `${name}: ${Object.keys(en).length} English keys, ${Object.keys(it).length} Italian keys, ${lines.length} problems`,
    );
    problems += lines.length;
}
process.exit(problems ? 1 : 0);
