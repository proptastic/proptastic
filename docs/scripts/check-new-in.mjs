// Every page that names what an edition's latest release hasn't got says so, with a badge.
//
// The pages document main; a reader installs the latest release. src/lib/released.mjs works out,
// from the contract and src/data/released.json, each word, type, setting and decision some
// edition's latest release lacks, and the release it arrives in. A page that names one, a setting
// by its variable, a word called or in code, a decision by its number, must carry
// <NewIn item="…" /> for it, which shows the badge to a reader who chose that edition. It fails,
// naming the page, the line and the item, on one that doesn't; and on a <NewIn> naming no item of
// the contract's. A <NewIn> whose item every release has shows nothing, and is listed so it can
// come out. It fails, too, while released.json's Java release isn't the build's version, which
// scripts/release-prepare.sh moves together.
//
//   node scripts/check-new-in.mjs
import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { EDITIONS, NEXT } from '../src/editions.mjs';
import { items, naming, unreleased } from '../src/lib/released.mjs';

/**
 * Pages whose own code, not proptastic's, has the name of a word: an order's `limit`, in a guide's
 * order book. What they name isn't the word, so they carry no badge for it.
 */
const THEIR_OWN = {
  'word:limit': [
    'guides/finding-a-deadlock.mdx',
    'guides/follow-a-model.mdx',
    'guides/from-code-to-design.mdx',
    'guides/from-design-to-code.mdx',
  ],
};

const NEW_IN = /<NewIn\s+item="(?<item>[^"]+)"/g;

/**
 * What one page has: `problems`, each a line saying what's missing; and `stale`, each <NewIn>
 * whose item every release has. `due` is unreleased's map of item to arrivals; `known`, every
 * item a <NewIn> may name; `own`, the items whose name is the page's own code's.
 */
export function checkPage(text, due, known, own = new Set()) {
  const lines = text.split('\n');
  const marked = new Set([...text.matchAll(NEW_IN)].map((m) => m.groups.item));
  const problems = [];
  const stale = [];
  for (const item of marked) {
    if (!known.has(item)) problems.push(`<NewIn item="${item}" /> names no word, type, setting or decision of the contract's`);
    else if (!due.has(item)) stale.push(item);
  }
  for (const [item, arrivals] of due) {
    if (marked.has(item) || own.has(item)) continue;
    const pattern = naming(item);
    const at = lines.findIndex((line) => !/<NewIn\s/.test(line) && pattern.test(line));
    if (at < 0) continue;
    const which = arrivals.map(({ label, latest, release: comes }) => `${label} ${latest} (it comes in ${comes})`).join(' or ');
    problems.push(`line ${at + 1}: names ${item}, which ${which} hasn't got: put <NewIn item="${item}" /> beside it`);
  }
  return { problems, stale };
}

function pages(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return pages(path);
    return path.endsWith('.mdx') ? [path] : [];
  });
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const read = (path) => JSON.parse(readFileSync(new URL(path, import.meta.url), 'utf8'));
  const contract = read('../../contract/v1.json');
  const released = read('../src/data/released.json');
  const build = readFileSync(new URL('../../build.gradle.kts', import.meta.url), 'utf8');
  const release = /^version = "(?<version>[^"]+)"$/m.exec(build)?.groups.version;
  let failed = false;
  if (released.java?.release !== release) {
    console.error(
      `check-new-in: the build is Java ${release}, and src/data/released.json says ${released.java?.release}: node scripts/released.mjs java`,
    );
    failed = true;
  }
  const due = unreleased({ contract, released, editions: EDITIONS, next: NEXT });
  const known = new Set([...items(contract), ...due.keys()]);
  const docs = fileURLToPath(new URL('../src/content/docs/', import.meta.url));
  let badged = 0;
  for (const path of pages(docs).sort()) {
    const page = relative(docs, path);
    const text = readFileSync(path, 'utf8');
    const { problems, stale } = checkPage(text, due, known, new Set(Object.keys(THEIR_OWN).filter((item) => THEIR_OWN[item].includes(page))));
    for (const problem of problems) {
      console.error(`${page}: ${problem}`);
      failed = true;
    }
    for (const item of stale) console.log(`check-new-in: ${page}'s <NewIn item="${item}" /> shows nothing now: take it out`);
    if (NEW_IN.test(text)) badged++;
    NEW_IN.lastIndex = 0;
  }
  console.log(`check-new-in: ${due.size} items some latest release lacks, badged on ${badged} pages`);
  for (const [item, arrivals] of [...due].sort(([a], [b]) => a.localeCompare(b))) {
    console.log(`  ${item}: ${arrivals.map(({ label, release: comes }) => `${label} ${comes}`).join(', ')}`);
  }
  if (failed) process.exit(1);
}
