// Every edition has a side wherever the home edition's code is shown, or says when it comes.
//
// A block a page holds to the Java build (`{/* snippet: … */}`, `output`, `passes`, `throws`,
// `warns` and `capture`, see DocsTest) is the Java edition's, unless it's in a language every
// edition shares: a TLA+ spec, TLC's config or a Lean model, and TLC's output (`capture:
// models/…`). Each Java block must be:
//
// - in the home edition's slot of an <EditionTabs>, whose every edition (src/editions.mjs) has a
//   slot with something in it: its own code, a capture, words, or <Coming edition="…" slice="…" />;
// - or in an <EditionOnly edition="java" why="…">, a part no other edition has, such as Kotlin;
// - or on a page marked as a whole, <Coming edition="…" slice="…" page />, for each other edition.
//
// It fails, naming the page and line, on a block that's none of these, and on a tab group missing
// an edition's slot.
//
// Each edition's side reads on its own, as a reader who chose that edition never sees the others:
// it fails on a side's prose that names another edition, or that calls its own "the Rust edition"
// or opens "In Rust", and on shared prose that says "in Java" or "the Rust edition", which belongs
// in the tabs. The pages that compare the editions (COMPARES) are left to do so. It lists every <Coming> marker with its slice, so what's left before a release
// is one list; `--release` fails while there is any, but for those the contract itself defers: a
// marker whose slice an edition's binding names as pending for a later version than the one being
// released, `Pending (1.2.0, LD8)`, is listed as deferred, and passes; so is every marker of an
// edition the contract doesn't yet keep (`status` not `kept`), as a new edition's are until its
// first release, whose own check requires none. A marker is deferred too when its slice is a card
// of an entry pending in the edition's adoption for a later version, as SW7's are.
//
// `--edition <id>` counts only that edition's markers, and `--version X.Y.Z` is the release, NEXT
// when not given: each edition's release check runs it for its own (decision 184).
//
//   node scripts/check-editions.mjs [--release [--edition <id>] [--version X.Y.Z]]
import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { EDITIONS, HOME, NEXT } from '../src/editions.mjs';

const BLOCK = /^\{\/\* (?<kind>snippet|output|passes|throws|warns|capture): (?<names>[^*]+?) \*\/\}$/;

/** The languages every edition shares: a block in one is no edition's own. */
const SHARED = new Set(['tla', 'tlc', 'tlc-cfg', 'lean', 'cfg', 'pluscal']);

const COMING = /<Coming\s[^>]*?edition="(?<edition>[^"]+)"[^>]*?slice="(?<slice>[^"]+)"[^>]*?>/g;

/** A binding the contract says is pending, and the version it targets: `Pending (1.2.0, LD8)`. */
const PENDING = /^Pending \((?:(?<version>\d+\.\d+\.\d+), )?(?<slice>[A-Za-z0-9]+)[,)]/;

/**
 * The slices `contract` defers past `release`, by edition: `rust LD8` when a Rust binding is
 * `Pending (1.2.0, LD8)`, or an entry of its adoption is pending for 1.2.0 with the card LD8, and
 * 1.2.0 is later than `release`. A binding pending with no version, or for `release` or earlier,
 * defers nothing.
 */
export function deferredSlices(contract, release) {
  const compare = (a, b) => {
    const [x, y] = [a, b].map((v) => v.split('.').map(Number));
    for (let i = 0; i < 3; i++) if (x[i] !== y[i]) return x[i] < y[i] ? -1 : 1;
    return 0;
  };
  const later = (version) => compare(version, release) > 0;
  const deferred = new Map();
  for (const [edition, { bindings = {}, adoption = {} }] of Object.entries(contract.editions ?? {})) {
    for (const text of Object.values(bindings)) {
      const pending = typeof text === 'string' && PENDING.exec(text);
      if (pending?.groups.version && later(pending.groups.version)) {
        deferred.set(`${edition} ${pending.groups.slice}`, pending.groups.version);
      }
    }
    // A card is deferred only when no entry pending with it is due by `release`, and then to the
    // earliest release one is planned for.
    const pending = Object.values(adoption).filter(({ state, target }) => state === 'pending' && /^\d+\.\d+\.\d+$/.test(target ?? ''));
    const due = new Set(pending.filter(({ target }) => !later(target)).flatMap(({ cards = [] }) => cards));
    for (const { cards = [], target } of pending.filter(({ target }) => later(target))) {
      for (const key of cards.filter((card) => !due.has(card)).map((card) => `${edition} ${card}`)) {
        if (!deferred.has(key) || compare(target, deferred.get(key)) < 0) deferred.set(key, target);
      }
    }
  }
  return deferred;
}

/** The editions `contract` doesn't keep yet, by id: those whose `status` isn't `kept`. */
export function unreleasedEditions(contract) {
  return new Set(
    Object.entries(contract.editions ?? {})
      .filter(([, { status }]) => status !== 'kept')
      .map(([edition]) => edition),
  );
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

/** The pages whose job is to compare the editions, where naming one beside another is the point. */
export const COMPARES = new Set(['editions.mdx', 'reference/vocabulary.mdx', 'guides/language-types.mdx']);

/** A line's prose: no code spans, no link targets. */
const prose = (line) => line.replace(/`[^`]*`/g, '').replace(/\]\([^)]*\)/g, ']');

/**
 * Where a page's prose names an edition where its reader may not have chosen it: each a line
 * saying what's wrong. On a side of the tabs, or in an <EditionOnly>, it may name its own edition
 * as the language, but not call itself "the Rust edition", open "In Rust", or name another. Outside
 * them, it may not say "in Java" or "the Rust edition": a sentence true of one edition goes in the
 * tabs.
 */
export function checkWording(text, editions = EDITIONS) {
  const labels = new Map(editions.map(({ id, label }) => [id, label]));
  const any = editions.map(({ label }) => label).join('|');
  const problems = [];
  let fence = false;
  let front = false;
  let side; // the edition whose side, or <EditionOnly>, the line is in
  for (const [index, line] of text.split('\n').entries()) {
    if (index === 0 && line === '---') {
      front = true;
      continue;
    }
    if (front) {
      if (line === '---') front = false;
      continue;
    }
    if (/^\s*```/.test(line)) {
      fence = !fence;
      continue;
    }
    if (fence) continue;
    const opened = line.match(/^(?:<div slot="|<EditionOnly edition=")(?<id>[^"]+)"/);
    if (opened) {
      side = opened.groups.id;
      continue;
    }
    if (/^(?:<\/div>|<\/EditionOnly>)/.test(line)) {
      side = undefined;
      continue;
    }
    if (/^\s*(?:<|\{\/\*|import )/.test(line)) continue;
    const words = prose(line);
    const at = `line ${index + 1}`;
    if (side !== undefined && labels.has(side)) {
      const own = labels.get(side);
      const others = editions.filter(({ id }) => id !== side).map(({ label }) => label);
      const named = others.find((label) => new RegExp(`\\b${label}\\b`).test(words));
      if (named) {
        problems.push(`${at}: the ${side} side names ${named}: say what it does, without the other edition`);
      } else if (new RegExp(`\\bthe ${own} edition\\b|^\\s*(?:- )?In ${own}\\b`, 'i').test(words)) {
        problems.push(`${at}: the ${side} side says "${own}" as if beside another: say what it does`);
      }
    } else if (side === undefined) {
      const named = words.match(new RegExp(`\\b(?:[Ii]n (?<a>${any})\\b(?!['’])|[Tt]he (?<b>${any}) edition\\b)`));
      if (named) {
        const label = named.groups.a ?? named.groups.b;
        problems.push(`${at}: shared prose names ${label}: say it for every reader, or put it in the tabs`);
      }
    }
  }
  return problems;
}

function pages(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return pages(path);
    return path.endsWith('.mdx') ? [path] : [];
  });
}

// Compared as real paths: run from a temporary folder on macOS, /var is /private/var.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  const docs = fileURLToPath(new URL('../src/content/docs/', import.meta.url));
  const args = process.argv.slice(2);
  const option = (name) => (args.includes(name) ? args[args.indexOf(name) + 1] : undefined);
  const release = args.includes('--release');
  const only = option('--edition');
  const version = option('--version') ?? NEXT;
  if (only && !EDITIONS.some(({ id }) => id === only)) throw new Error(`no edition ${only}: ${EDITIONS.map(({ id }) => id).join(', ')}`);
  if (!/^\d+\.\d+\.\d+$/.test(version)) throw new Error(`--version ${version} isn't X.Y.Z`);
  let failed = false;
  const markers = [];
  for (const path of pages(docs).sort()) {
    const page = relative(docs, path);
    const text = readFileSync(path, 'utf8');
    const { problems, coming } = checkPage(text);
    if (!COMPARES.has(page.split('\\').join('/'))) problems.push(...checkWording(text));
    for (const problem of problems) {
      console.error(`${page}: ${problem}`);
      failed = true;
    }
    for (const marker of coming) markers.push({ ...marker, at: page });
  }
  // Grouped by hand, not Map.groupBy: a release check runs this on the runner's own Node, which
  // may be older than 21.
  const bySlice = new Map();
  for (const marker of markers) {
    const key = `${marker.edition} ${marker.slice}`;
    bySlice.set(key, [...(bySlice.get(key) ?? []), marker]);
  }
  console.log(`check-editions: ${markers.length} parts marked as coming`);
  for (const [key, all] of [...bySlice].sort(([a], [b]) => a.localeCompare(b))) {
    const [edition, slice] = key.split(' ');
    console.log(`  ${edition} ${slice}: ${all.length}`);
    for (const { at, line, page } of all) console.log(`    ${at}:${line}${page ? ' (the whole page)' : ''}`);
  }
  if (release) {
    const contract = JSON.parse(readFileSync(new URL('../../contract/v1.json', import.meta.url), 'utf8'));
    const deferred = deferredSlices(contract, version);
    const unreleased = unreleasedEditions(contract);
    const due = [];
    for (const [key, all] of bySlice) {
      const [edition] = key.split(' ');
      if (only && edition !== only) continue;
      if (unreleased.has(edition)) console.log(`check-editions: not released yet ${key}: ${all.length}, ${edition} isn't kept in the contract`);
      else if (deferred.has(key)) console.log(`check-editions: deferred ${key}: ${all.length}, pending for ${deferred.get(key)} in the contract`);
      else due.push(...all);
    }
    if (due.length > 0) {
      console.error(`check-editions: ${only ? `${only} ${version}` : `a release, ${version},`} has every side written, and ${due.length} are still coming`);
      failed = true;
    }
  }
  if (failed) process.exit(1);
}
