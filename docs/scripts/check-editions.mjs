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
// F# is written by the C# edition (`of` in src/editions.mjs), so its side may be left out where C#'s
// says the same to its reader. Where C#'s has C# in it, or an F# side still shows C#, it's listed as
// `fsharp`'s, "shown in C#", and C#'s release has none left.
//
// D8 (decision 184) asks more of the parts one edition has and of what every reader sees:
// `checkParts` holds each <EditionOnly> to a `difference` the contract has, and each <Coming> to a
// card the contract has pending; `checkShared` fails shared prose that spells a contract word in
// one edition's casing or names one edition's toolchain alone.
//
// `--edition <id>` counts only that edition's markers, and `--version X.Y.Z` is the release, NEXT
// when not given: each edition's release check runs it for its own (decision 184).
//
//   node scripts/check-editions.mjs [--release [--edition <id>] [--version X.Y.Z]]
import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { contractId, EDITIONS, HOME, NEXT } from '../src/editions.mjs';
import { needsFSharp } from '../src/lib/dotnet-sides.mjs';

const BLOCK = /^\{\/\* (?<kind>snippet|output|passes|throws|warns|capture): (?<names>[^*]+?) \*\/\}$/;

/** What a part an F# reader sees in C# is listed as, in place of a slice. */
export const BORROWED = 'in-csharp';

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
export function checkPage(text, editions = EDITIONS, home = HOME, words = []) {
  const others = editions.filter(({ id, of }) => id !== home && of === undefined).map(({ id }) => id);
  const written = editions.filter(({ of }) => of !== undefined);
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
      for (const { id, of } of written) {
        const content = group.slots.get(id);
        if (content?.trim() === '') problems.push(`line ${group.line}: the tabs' ${id} side is empty: write it, or leave it out to show ${of}'s`);
        else if (needsFSharp(content ?? group.slots.get(of) ?? '', words)) {
          coming.push({ edition: id, slice: BORROWED, line: group.line, page: false });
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
    if (/^<EditionOnly\b/.test(line)) {
      only++;
      // A part of C#'s that an F# reader sees too, as it isn't `except` for them.
      for (const { id, of } of written) {
        if (!line.includes(`edition="${of}"`) || line.includes(`except="${id}"`)) continue;
        let depth = 0;
        let mine = true; // outside a part inside it that's one language's alone
        const seen = [];
        for (const inside of lines.slice(index + 1)) {
          if (/^<EditionOnly\b/.test(inside)) [depth, mine] = [depth + 1, false];
          else if (/^<\/EditionOnly>/.test(inside)) {
            if (depth === 0) break;
            [depth, mine] = [depth - 1, depth === 1];
          } else if (mine) seen.push(inside);
        }
        if (needsFSharp(seen.join('\n'), words)) coming.push({ edition: id, slice: BORROWED, line: index + 1, page: false });
      }
    }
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
      const named = others.find((label) => new RegExp(`\\b${label}(?![\\w#])`).test(words));
      if (named) {
        problems.push(`${at}: the ${side} side names ${named}: say what it does, without the other edition`);
      } else if (new RegExp(`\\bthe ${own} edition\\b|^\\s*(?:- )?In ${own}(?![\\w#])`, 'i').test(words)) {
        problems.push(`${at}: the ${side} side says "${own}" as if beside another: say what it does`);
      }
    } else if (side === undefined) {
      const named = words.match(new RegExp(`\\b(?:[Ii]n (?<a>${any})(?![\\w#'’])|[Tt]he (?<b>${any}) edition\\b)`));
      if (named) {
        const label = named.groups.a ?? named.groups.b;
        problems.push(`${at}: shared prose names ${label}: say it for every reader, or put it in the tabs`);
      }
    }
  }
  return problems;
}

// D8 (decision 184): a part only some editions have says why, by the contract, and shared prose
// reads right whichever edition the reader chose.

const ATTRIBUTE = (name) => new RegExp(`\\b${name}="(?<value>[^"]*)"`);

/** The page's frontmatter as `key: value` lines, values unparsed: `editions: [java]`. */
export function frontmatter(text) {
  const lines = text.split('\n');
  if (lines[0] !== '---') return new Map();
  const end = lines.indexOf('---', 1);
  return new Map(
    lines
      .slice(1, end < 0 ? 1 : end)
      .map((line) => line.match(/^(?<key>[A-Za-z]+):\s*(?<value>.*)$/))
      .filter(Boolean)
      .map(({ groups }) => [groups.key, groups.value.replace(/^["']|["']$/g, '')]),
  );
}

/** The editions a page is marked as being about as a whole, `editions: [java]`; none for most. */
export function pageEditions(text) {
  const said = frontmatter(text).get('editions');
  return said === undefined ? [] : said.replace(/^\[|\]$/g, '').split(',').map((id) => id.trim()).filter(Boolean);
}

/** Whether the contract's difference is about `edition`: every edition's (`each`), or it lists it. */
const covers = (difference, edition) =>
  difference.each === true || (difference.editions ?? []).includes(contractId(edition));

/**
 * What's wrong with the differences `said` names for a part only `edition` has: each must be one
 * the contract has, not retired, and between them they're about `edition`, or about every
 * edition the part leaves out, as a part telling Java's readers it has no async steps is about
 * Rust's and Swift's.
 */
function differenceProblems(said, edition, contract, others) {
  if (said === undefined || said.trim() === '') {
    return [`the ${edition} part names no difference: difference="…", the contract's difference that says why only ${edition} has it`];
  }
  const byId = new Map(contract.differences.map((difference) => [difference.id, difference]));
  const problems = [];
  const named = [];
  for (const id of said.trim().split(/\s+/)) {
    const difference = byId.get(id);
    if (difference === undefined) problems.push(`the ${edition} part names ${id}, which isn't one of the contract's differences`);
    else if (Object.hasOwn(difference, 'retired')) problems.push(`the ${edition} part names ${id}, which the contract has retired: ${difference.retired}`);
    else named.push(difference);
  }
  if (problems.length > 0) return problems;
  const about = (id) => named.some((difference) => covers(difference, id));
  if (!about(edition) && !others.every(about)) {
    return [`the ${edition} part names ${said.trim()}, which isn't about ${edition}, nor about every edition the part leaves out`];
  }
  return [];
}

/** The board cards `edition`'s pending entries and bindings name: the slices a <Coming> may cite. */
export function pendingCards(contract, edition) {
  const { adoption = {}, bindings = {} } = contract.editions?.[edition] ?? {};
  const cards = Object.values(adoption)
    .filter(({ state }) => state === 'pending')
    .flatMap(({ cards: named = [] }) => named);
  const pending = Object.values(bindings)
    .map((text) => typeof text === 'string' && PENDING.exec(text))
    .filter(Boolean)
    .map(({ groups }) => groups.slice);
  return new Set([...cards, ...pending]);
}

/**
 * Where a page's parts for some editions don't say why, by the contract: each a line saying
 * what's wrong. An <EditionOnly> names its `difference`, the contract's ids, space-separated; a
 * page marked `editions: [java]` names its `difference:` in its frontmatter the same way; and a
 * <Coming> names a slice that's a card of an entry the contract has pending for that edition, so
 * it's planned for a release, or is an edition's the contract doesn't keep yet.
 */
export function checkParts(text, contract, editions = EDITIONS) {
  const ids = editions.map(({ id }) => id);
  const problems = [];
  const marked = pageEditions(text);
  if (marked.length > 0) {
    const unknown = marked.filter((id) => !ids.includes(id));
    if (unknown.length > 0) problems.push(`line 1: editions: names ${unknown.join(', ')}, which src/editions.mjs hasn't`);
    for (const edition of marked.filter((id) => ids.includes(id))) {
      const others = ids.filter((id) => !marked.includes(id));
      for (const problem of differenceProblems(frontmatter(text).get('difference'), edition, contract, others)) {
        problems.push(`line 1: ${problem.replace(' part ', ' page ')}`);
      }
    }
  }
  const unreleased = unreleasedEditions(contract);
  for (const [index, line] of text.split('\n').entries()) {
    for (const [tag] of line.matchAll(/<EditionOnly\b[^>]*>/g)) {
      const edition = ATTRIBUTE('edition').exec(tag)?.groups.value;
      if (!ids.includes(edition)) continue; // the component refuses it as the page builds
      const said = ATTRIBUTE('difference').exec(tag)?.groups.value;
      const others = ids.filter((id) => id !== edition);
      for (const problem of differenceProblems(said, edition, contract, others)) problems.push(`line ${index + 1}: ${problem}`);
    }
    for (const m of line.matchAll(COMING)) {
      const { edition, slice } = m.groups;
      if (unreleased.has(edition) || pendingCards(contract, edition).has(slice)) continue;
      problems.push(`line ${index + 1}: the ${edition} side coming with ${slice} has no entry pending for it in the contract: add ${slice} to the cards of the entry it makes true`);
    }
  }
  return problems;
}

/**
 * What only some languages write or have: a call with an arrow or a method reference, a language's
 * own types and keywords, a library or tool of one's. In shared prose they're noise to everybody
 * else, or wrong: `Integer.parseInt` told to a Swift reader. <Each java="…" rust="…" … /> gives
 * each language its own, and what takes more than a phrase goes in the tabs.
 */
const FOREIGN = [
  /(?<=`[^`]*)(?:(?<!\|)->|=>|\b(?!mbt::)[A-Za-z_]\w*::(?=[A-Za-z_<])|\.class\b|\bimplements\b)(?=[^`]*`)/,
  /`(?:ReentrantLock|synchronized|volatile|Optional|LocalDate|BigDecimal|RoundingMode|TreeSet|HashMap|HashSet|Comparator|String|PathBuf|Result|byte\[\]|hashCode|compareTo|toString|equals|rust_decimal)`/,
  /`(?:Integer|Long|List|Optional|Path|Comparator|Duration|Money|Model|DateTime)\.[^`]*`/,
  /`@[A-Z][^`]*`/,
  /`[^`]*(?:replaceAll|toLowerCase|unlock\(\)|newCondition|\.whileLocked|assertThat|java\.|io\.proptastic|org\.)[^`]*`/,
  /\b(?:annotation processor|Error Prone|Joda|Kotlin|jcstress)\b/,
];

/**
 * Where a page's shared prose has what only some languages do, each a line saying what's wrong. A
 * page marked `editions: [java]` is that edition's as a whole.
 */
export function checkForeign(text) {
  if (pageEditions(text).length > 0) return [];
  return sharedLines(text).flatMap(({ line, seen }) => {
    const found = FOREIGN.map((pattern) => pattern.exec(seen)?.[0]).find(Boolean);
    return found ? [`line ${line}: shared prose has ${found.replaceAll('`', '')}, which only some languages do: <Each java="…" rust="…" … />, or put it in the tabs`] : [];
  });
}

/** Each line every reader sees, headings among them, outside code blocks, the tabs and one edition's parts. */
function sharedLines(text) {
  const shared = [];
  let front = false;
  let fence = false;
  let depth = 0;
  for (const [index, raw] of text.split('\n').entries()) {
    if (raw === '---' && (index === 0 || front)) {
      front = index === 0;
      continue;
    }
    if (front) continue;
    if (/^\s*```/.test(raw)) {
      fence = !fence;
      continue;
    }
    if (fence || /^import /.test(raw)) continue;
    if (/^<EditionTabs\b/.test(raw) || (/^<EditionOnly\b/.test(raw) && !/<\/EditionOnly>/.test(raw))) depth++;
    else if (/^<\/Edition(?:Tabs|Only)>/.test(raw)) depth--;
    else if (depth === 0) {
      const seen = raw
        .replace(/<EditionOnly\b[^>]*>.*?<\/EditionOnly>/g, '')
        .replace(/<(?:Each|Word)\b(?:[^>"]|"[^"]*")*\/>/g, '')
        .replace(/\{\/\*.*?\*\/\}/g, '')
        .replace(/\]\([^)]*\)/g, ']');
      shared.push({ line: index + 1, seen });
    }
  }
  return shared;
}

const snake = (word) => word.replace(/(?<lower>[a-z0-9])(?<upper>[A-Z])/g, '$<lower>_$<upper>').toLowerCase();

/**
 * The contract's words one edition's casing spells its own way, `atMost` and `at_most`, each
 * form with the word it's a form of.
 */
export function casedWords(contract) {
  return new Map(
    contract.words
      .map(({ word }) => word)
      .filter((word) => word !== snake(word))
      .flatMap((word) => [[word, word], [snake(word), word]]),
  );
}

const escaped = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/**
 * Where a page's shared parts, outside the tabs and <EditionOnly>, read as one edition's: each a
 * line saying what's wrong. Prose, code spans, hand-written code blocks and tab labels count, as
 * every reader sees them:
 *
 * - a contract word one edition's casing spells its own way, `atMost` or `at_most`, where
 *   <Word name="atMost" /> shows each reader their edition's;
 * - a paragraph naming the toolchain of some editions but not all (`tools` in src/editions.mjs),
 *   Gradle with no cargo or SwiftPM beside it, which belongs in the tabs.
 *
 * A page marked `editions: [java]` is that edition's as a whole, and isn't shared.
 */
export function checkShared(text, words, editions = EDITIONS) {
  if (pageEditions(text).length > 0) return [];
  const forms = [...words.keys()].sort((a, b) => b.length - a.length);
  const word = forms.length > 0 ? new RegExp(`(?<![\\w])(?<form>${forms.map(escaped).join('|')})(?![\\w])`, 'g') : undefined;
  const tools = editions.map(({ id, tools: names = [] }) => ({
    id,
    pattern: names.length > 0 ? new RegExp(`(?<![\\w-])(?:${names.map(escaped).join('|')})(?![\\w-])`) : undefined,
  }));
  const problems = [];
  let paragraph; // the open paragraph: its first line and the editions its toolchain names name
  const close = () => {
    if (paragraph !== undefined && paragraph.named.size > 0 && paragraph.named.size < editions.length) {
      const only = editions.filter(({ id }) => paragraph.named.has(id)).map(({ label }) => label);
      problems.push(`line ${paragraph.line}: shared prose names ${only.join(' and ')}'s toolchain alone: name every edition's, or put it in the tabs`);
    }
    paragraph = undefined;
  };
  let front = false;
  let fence = false;
  let depth = 0; // how deep in the tabs' sides and <EditionOnly> parts
  for (const [index, raw] of text.split('\n').entries()) {
    if (index === 0 && raw === '---') {
      front = true;
      continue;
    }
    if (front) {
      if (raw === '---') front = false;
      continue;
    }
    if (/^\s*```/.test(raw)) fence = !fence;
    if (!fence) {
      if (/^<EditionTabs\b/.test(raw) || (/^<EditionOnly\b/.test(raw) && !/<\/EditionOnly>/.test(raw))) {
        close();
        depth++;
        continue;
      }
      if (/^<\/EditionTabs>/.test(raw) || /^<\/EditionOnly>/.test(raw)) {
        close();
        depth--;
        continue;
      }
    }
    if (depth > 0) continue;
    if (raw.trim() === '' || (!fence && /^import /.test(raw))) {
      close();
      continue;
    }
    // What a reader sees: no inline parts of one edition, no comments, no link targets, and of a
    // component's tag only its label or title.
    const seen = raw
      .replace(/<EditionOnly\b[^>]*>.*?<\/EditionOnly>/g, '')
      .replace(/\{\/\*.*?\*\/\}/g, '')
      .replace(/\]\([^)]*\)/g, ']')
      .replace(/<\/?[A-Za-z][^>]*?\/?>/g, (tag) => [...tag.matchAll(/\b(?:label|title)="(?<said>[^"]*)"/g)].map(({ groups }) => ` ${groups.said} `).join(''));
    paragraph ??= { line: index + 1, named: new Set() };
    for (const { id, pattern } of tools) if (pattern?.test(seen)) paragraph.named.add(id);
    for (const m of word ? seen.matchAll(word) : []) {
      const form = m.groups.form;
      problems.push(`line ${index + 1}: shared prose spells ${form} as one edition does: <Word name="${words.get(form)}" />, or put it in the tabs`);
    }
  }
  close();
  return problems.sort((a, b) => Number(a.match(/\d+/)[0]) - Number(b.match(/\d+/)[0]));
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
  const contract = JSON.parse(readFileSync(new URL('../../contract/v1.json', import.meta.url), 'utf8'));
  const words = casedWords(contract);
  const contractWords = contract.words.map(({ word }) => word);
  let failed = false;
  const markers = [];
  for (const path of pages(docs).sort()) {
    const page = relative(docs, path);
    const text = readFileSync(path, 'utf8');
    const { problems, coming } = checkPage(text, EDITIONS, HOME, contractWords);
    problems.push(...checkParts(text, contract));
    if (!COMPARES.has(page.split('\\').join('/'))) problems.push(...checkWording(text), ...checkShared(text, words), ...checkForeign(text));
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
    const deferred = deferredSlices(contract, version);
    const unreleased = unreleasedEditions(contract);
    const due = [];
    for (const [key, all] of bySlice) {
      const [edition] = key.split(' ');
      if (only && edition !== only && contractId(edition) !== only) continue;
      if (unreleased.has(contractId(edition))) console.log(`check-editions: not released yet ${key}: ${all.length}, ${edition} isn't kept in the contract`);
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
