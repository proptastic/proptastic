#!/usr/bin/env node
// Whether the docs site lags behind an edition's release (decision 184): nothing else notices when
// an edition releases and the site still says the release before, so this runs every night
// (.github/workflows/docs-lag.yml), which opens one issue while anything lags, keeps it up to date
// and closes it once nothing does. Three things are checked:
//
// - released.json names each edition's latest release tag, so <NewIn> badges what that release
//   lacks, not the one before (scripts/released.mjs writes it);
// - each pin under docs/src/data, the Rust and Swift editions' docs exports and the command's
//   declarations, was taken at or after its repository's latest release, so the site shows what
//   that release brought;
// - each edition's API reference serves for its latest release, at its `docs.reference` in the
//   contract (D7). An edition whose D7 is pending is listed with its cards, not counted: the
//   contract already says when it comes. javadoc.io answers 200 for a version it has no pages for,
//   so Java's is asked for the release's own index page.
//
// It reads GitHub through `gh`, signed in (GH_TOKEN in a workflow), and the references over HTTPS.
// It prints what it found, and with `--markdown FILE` writes it there for the issue. It exits 0
// when nothing lags, 1 when something does, and 2 when it couldn't tell.
//
//   node scripts/docs-lag.mjs [--markdown FILE]
import { execFileSync } from 'node:child_process';
import { readFileSync, realpathSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

/** Each edition's repository, where its release tags are. */
export const REPOSITORIES = {
  java: 'proptastic/proptastic',
  rust: 'proptastic/proptastic-rs',
  swift: 'proptastic/proptastic-swift',
};

/** The pins the site renders from, by file under docs/src/data, and whose releases they follow. */
export const PINS = {
  'rust/pin.json': 'rust',
  'swift/pin.json': 'swift',
  'cli/pin.json': 'rust',
};

/** `1.2.1` from a tag `v1.2.1`. */
export const version = (tag) => tag.replace(/^v/, '');

/**
 * The URL that answers 200 only when the reference for `version` is there: the contract's
 * `reference` with the version in it, but for javadoc.io, whose page for any version answers 200,
 * the release's own index page.
 */
export function servedAt(reference, release) {
  const url = reference.replace('{version}', release);
  const javadoc = url.match(/^https:\/\/javadoc\.io\/doc\/(?<coordinates>[^/]+\/[^/]+\/[^/]+)\/?$/);
  return javadoc ? `https://javadoc.io/static/${javadoc.groups.coordinates}/index.html` : url;
}

/**
 * What lags, from what was read: `released` (released.json), `pins` (each pin file's edition and
 * date), `latest` (each edition's latest tag and its date), the contract's editions, and
 * `serves`, whether each reference URL answered 200. Each finding is a line for the issue;
 * `pending` lists the references the contract has yet to publish.
 */
export function lag({ released, pins, latest, editions, serves }) {
  const findings = [];
  const pending = [];
  for (const [edition, { tag }] of Object.entries(latest)) {
    const said = released[edition]?.release;
    if (said !== version(tag)) {
      findings.push(
        `released.json says ${edition}'s latest release is ${said ?? 'nothing'}, but its latest tag is ${tag}: run \`node scripts/released.mjs ${edition}\`.`,
      );
    }
  }
  for (const [file, { edition, date, commit }] of Object.entries(pins)) {
    const { tag, date: tagged } = latest[edition];
    if (Date.parse(date) < Date.parse(tagged)) {
      findings.push(
        `docs/src/data/${file} pins ${commit.slice(0, 7)} of ${date.slice(0, 10)}, before ${edition}'s ${tag} of ${tagged.slice(0, 10)}: pin it again.`,
      );
    }
  }
  for (const [edition, { tag }] of Object.entries(latest)) {
    const { docs = {}, adoption = {} } = editions[edition] ?? {};
    if (docs.reference === undefined) continue;
    const url = servedAt(docs.reference, version(tag));
    if (adoption.D7?.state !== 'implemented') {
      pending.push(`${edition}'s API reference for ${tag} is pending in the contract (${(adoption.D7?.cards ?? []).join(', ')}), so it isn't checked: ${url}`);
    } else if (!serves[url]) {
      findings.push(`${edition}'s API reference for ${tag} doesn't serve: ${url}`);
    }
  }
  return { findings, pending };
}

/** The report, in Markdown, for the issue and the log. */
export function report({ findings, pending }) {
  const lines = findings.length > 0 ? ['The docs lag behind a release:', '', ...findings.map((line) => `- ${line}`)] : ['Nothing lags.'];
  if (pending.length > 0) lines.push('', 'Not checked:', '', ...pending.map((line) => `- ${line}`));
  return `${lines.join('\n')}\n`;
}

const gh = (path, query) => execFileSync('gh', ['api', path, '-q', query], { encoding: 'utf8' }).trim();

/** Whether `url` answers 200, following redirects, asked twice before it's taken as not. */
async function answers(url) {
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const response = await fetch(url, { redirect: 'follow', signal: AbortSignal.timeout(30_000) });
      if (response.status === 200) return true;
    } catch {
      // Asked again below, then taken as not serving.
    }
  }
  return false;
}

async function main(args) {
  const markdown = args.includes('--markdown') ? args[args.indexOf('--markdown') + 1] : undefined;
  const read = (path) => JSON.parse(readFileSync(join(root, path), 'utf8'));
  const released = read('docs/src/data/released.json');
  const { editions } = read('contract/v1.json');
  const latest = {};
  for (const [edition, repository] of Object.entries(REPOSITORIES)) {
    const tag = gh(`repos/${repository}/releases/latest`, '.tag_name');
    latest[edition] = { tag, date: gh(`repos/${repository}/commits/${tag}`, '.commit.committer.date') };
  }
  const pins = {};
  for (const [file, edition] of Object.entries(PINS)) {
    const { commit, date } = read(`docs/src/data/${file}`);
    pins[file] = { edition, commit, date };
  }
  const serves = {};
  for (const [edition, { tag }] of Object.entries(latest)) {
    const reference = editions[edition]?.docs?.reference;
    if (reference) {
      const url = servedAt(reference, version(tag));
      serves[url] = await answers(url);
    }
  }
  const found = lag({ released, pins, latest, editions, serves });
  const text = report(found);
  process.stdout.write(text);
  if (markdown) writeFileSync(markdown, text);
  return found.findings.length > 0 ? 1 : 0;
}

// Compared as real paths: run from a temporary folder on macOS, /var is /private/var.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  main(process.argv.slice(2)).then(
    (code) => process.exit(code),
    (error) => {
      console.error(`docs-lag: couldn't tell: ${error.message}`);
      process.exit(2);
    },
  );
}
