// Every edition has a side wherever the home edition's code is shown, or says when it comes.
//
// A block a page holds to the Java build (`{/* snippet: … */}`, `output`, `passes`, `throws` and
// `capture`, see DocsTest) is the Java edition's, unless it's in a language every edition shares:
// a TLA+ spec, TLC's config or a Lean model, and TLC's output (`capture: models/…`). Each Java
// block must be:
//
// - in the home edition's slot of an <EditionTabs>, whose every edition (src/editions.mjs) has a
//   slot with something in it: its own code, a capture, words, or <Coming edition="…" slice="…" />;
// - or in an <EditionOnly edition="java" why="…">, a part no other edition has, such as Kotlin;
// - or on a page marked as a whole, <Coming edition="…" slice="…" page />, for each other edition.
//
// It fails, naming the page and line, on a block that's none of these, and on a tab group missing
// an edition's slot. It lists every <Coming> marker with its slice, so what's left before a release
// is one list; `--release` fails while there is any, but for those the contract itself defers: a
// marker whose slice an edition's binding names as pending for a later version than the one being
// released, `Pending (1.2.0, LD8)`, is listed as deferred, and passes.
//
//   node scripts/check-editions.mjs [--release]
import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { EDITIONS, HOME, NEXT } from '../src/editions.mjs';

const BLOCK = /^\{\/\* (?<kind>snippet|output|passes|throws|capture): (?<names>[^*]+?) \*\/\}$/;

/** The languages every edition shares: a block in one is no edition's own. */
const SHARED = new Set(['tla', 'tlc', 'tlc-cfg', 'lean', 'cfg', 'pluscal']);

const COMING = /<Coming\s[^>]*?edition="(?<edition>[^"]+)"[^>]*?slice="(?<slice>[^"]+)"[^>]*?>/g;

/** A binding the contract says is pending, and the version it targets: `Pending (1.2.0, LD8)`. */
const PENDING = /^Pending \((?:(?<version>\d+\.\d+\.\d+), )?(?<slice>[A-Za-z0-9]+)[,)]/;

/**
 * The slices `contract` defers past `release`, by edition: `rust LD8` when a Rust binding is
 * `Pending (1.2.0, LD8)` and 1.2.0 is later than `release`. A binding pending with no version, or
 * for `release` or earlier, defers nothing.
 */
export function deferredSlices(contract, release) {
  const later = (version) => {
    const [a, b] = [version, release].map((v) => v.split('.').map(Number));
    for (let i = 0; i < 3; i++) if (a[i] !== b[i]) return a[i] > b[i];
    return false;
  };
  const deferred = new Map();
  for (const [edition, { bindings = {} }] of Object.entries(contract.editions ?? {})) {
    for (const text of Object.values(bindings)) {
      const pending = typeof text === 'string' && PENDING.exec(text);
      if (pending?.groups.version && later(pending.groups.version)) {
        deferred.set(`${edition} ${pending.groups.slice}`, pending.groups.version);
      }
    }
  }
  return deferred;
}

/** Whether the block at `at`, its marker matched as `marker`, is the home edition's own. */
function isHomes(marker, lines, at) {
  const fence = lines[at + 1] ?? '';
  const language = fence.replace(/^```/, '').split(/\s/)[0];
  if (SHARED.has(language)) return false;
  return !(marker.groups.kind === 'capture' && marker.groups.names.startsWith('models/'));
}

/**
 * What one page has: `problems`, each a line saying what's missing; and `coming`, each marker with
 * its edition, slice and line.
 */
export function checkPage(text, editions = EDITIONS, home = HOME) {
  const others = editions.map(({ id }) => id).filter((id) => id !== home);
  const lines = text.split('\n');
  const problems = [];
  const coming = [];
  for (const [index, line] of lines.entries()) {
    for (const m of line.matchAll(COMING)) {
      coming.push({ edition: m.groups.edition, slice: m.groups.slice, line: index + 1, page: /\spage\b/.test(m[0]) });
    }
  }
  const wholePage = new Set(coming.filter(({ page }) => page).map(({ edition }) => edition));
  let group; // the open <EditionTabs>: its first line and its slots' contents by edition
  let slot; // the edition whose slot is open
  let only = 0; // how deep in <EditionOnly> parts
  for (const [index, line] of lines.entries()) {
    if (/^<EditionTabs\b/.test(line)) {
      group = { line: index + 1, slots: new Map() };
      continue;
    }
    if (/^<\/EditionTabs>/.test(line)) {
      for (const id of [home, ...others]) {
        const content = group.slots.get(id);
        if (content === undefined) {
          problems.push(`line ${group.line}: the tabs have no ${id} side: <div slot="${id}">`);
        } else if (content.trim() === '') {
          problems.push(`line ${group.line}: the tabs' ${id} side is empty: write it, or <Coming edition="${id}" slice="…" />`);
        }
      }
      group = undefined;
      continue;
    }
    if (group !== undefined) {
      const opened = line.match(/^<div slot="(?<id>[^"]+)">/);
      if (opened) {
        slot = opened.groups.id;
        group.slots.set(slot, '');
        continue;
      }
      if (/^<\/div>/.test(line)) {
        slot = undefined;
        continue;
      }
      if (slot !== undefined) group.slots.set(slot, `${group.slots.get(slot)}${line}\n`);
    }
    if (/^<EditionOnly\b/.test(line)) only++;
    if (/^<\/EditionOnly>/.test(line)) only--;
    const marker = line.match(BLOCK);
    if (!marker || !isHomes(marker, lines, index)) continue;
    // A block in a tab is that tab's edition's own, whatever its kind.
    if (only > 0 || (group !== undefined && slot !== undefined)) continue;
    const missing = others.filter((id) => !wholePage.has(id));
    if (missing.length > 0) {
      problems.push(`line ${index + 1}: ${marker.groups.kind} ${marker.groups.names} has no ${missing.join(' or ')} side: put it in <EditionTabs>`);
    }
  }
  return { problems, coming };
}

function pages(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return pages(path);
    return path.endsWith('.mdx') ? [path] : [];
  });
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const docs = fileURLToPath(new URL('../src/content/docs/', import.meta.url));
  const release = process.argv.includes('--release');
  let failed = false;
  const markers = [];
  for (const path of pages(docs).sort()) {
    const page = relative(docs, path);
    const { problems, coming } = checkPage(readFileSync(path, 'utf8'));
    for (const problem of problems) {
      console.error(`${page}: ${problem}`);
      failed = true;
    }
    for (const marker of coming) markers.push({ ...marker, at: page });
  }
  const bySlice = Map.groupBy(markers, ({ edition, slice }) => `${edition} ${slice}`);
  console.log(`check-editions: ${markers.length} parts marked as coming`);
  for (const [key, all] of [...bySlice].sort(([a], [b]) => a.localeCompare(b))) {
    const [edition, slice] = key.split(' ');
    console.log(`  ${edition} ${slice}: ${all.length}`);
    for (const { at, line, page } of all) console.log(`    ${at}:${line}${page ? ' (the whole page)' : ''}`);
  }
  if (release) {
    const contract = JSON.parse(readFileSync(new URL('../../contract/v1.json', import.meta.url), 'utf8'));
    const deferred = deferredSlices(contract, NEXT);
    const due = [];
    for (const [key, all] of bySlice) {
      if (deferred.has(key)) console.log(`check-editions: deferred ${key}: ${all.length}, pending for ${deferred.get(key)} in the contract`);
      else due.push(...all);
    }
    if (due.length > 0) {
      console.error(`check-editions: a release has every edition's side written, and ${due.length} are still coming`);
      failed = true;
    }
  }
  if (failed) process.exit(1);
}
