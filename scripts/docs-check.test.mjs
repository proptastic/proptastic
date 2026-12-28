// Tests for docs-check.mjs: node --test scripts/docs-check.test.mjs
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { load } from './contract.mjs';
import {
  changelogProblems,
  check,
  contributingProblems,
  fences,
  filesProblems,
  headings,
  heldProblems,
  latest,
  lintProblems,
  readmeProblems,
  repository,
  verdict,
} from './docs-check.mjs';

const contract = () => load();
const swift = () => contract().editions.swift.docs;
const ROOT = fileURLToPath(new URL('..', import.meta.url));

/** A README with every heading and link D2 asks of Swift. */
const README = [
  '# proptastic for Swift',
  '## A property in Swift',
  '## Install',
  '## Status',
  'See [the docs](https://docs.proptastic.io/), [the editions](https://docs.proptastic.io/editions/),',
  '[the changes](CHANGELOG.md), [security](SECURITY.md) and',
  '[the reference](https://swiftpackageindex.com/proptastic/proptastic-swift/v1.2.1/documentation/proptastic).',
  '## Contributing',
  '## Licence',
  '',
].join('\n');

test('a heading inside fenced code is code', () => {
  assert.deepEqual(headings('## One\n```rust\n## not a heading\n#[test]\n```\n### Two ##\n'), ['One', 'Two']);
});

test('a closing run of #s follows a space, so a heading may end in one', () => {
  assert.deepEqual(headings('## A property in C#\n## Install ##\n## C# #\n'), ['A property in C#', 'Install', 'C#']);
});

test("a fence's language, and the marker line above it, blank lines between", () => {
  const text = '<!-- snippet: sort -->\n\n```swift title="Sort.swift"\nlet x = 1\n```\n\n```sh\nswift test\n```\n';
  assert.deepEqual(fences(text), [
    { language: 'swift', line: 3, above: '<!-- snippet: sort -->' },
    { language: 'sh', line: 7, above: '```' },
  ]);
});

test('D1: each file every edition has', () => {
  const have = new Set(contract().docs.requirements.find((r) => r.id === 'D1').files);
  have.delete('SECURITY.md');
  assert.deepEqual(filesProblems(contract(), (file) => have.has(file)), ["there's no SECURITY.md"]);
});

test("D2: the README's headings and links, the edition's label and reference filled in", () => {
  assert.deepEqual(readmeProblems(contract(), swift(), README), []);
  const thin = README.replace('## Install\n', '').replace(/\[the reference\]\([^)]*\)/, '');
  assert.deepEqual(readmeProblems(contract(), swift(), thin), [
    'README.md has no heading "Install"',
    "README.md doesn't link https://swiftpackageindex.com/proptastic/proptastic-swift/",
  ]);
  assert.deepEqual(readmeProblems(contract(), contract().editions.rust.docs, README).slice(0, 1), ['README.md has no heading "A property in Rust"']);
});

test("D2: a link to the repository's file may be its address there, as a registry's README needs", () => {
  const repository = 'https://github.com/proptastic/proptastic-swift';
  const absolute = README.replaceAll('](CHANGELOG.md)', `](${repository}/blob/main/CHANGELOG.md)`).replaceAll('](SECURITY.md)', `](${repository}/blob/main/SECURITY.md)`);
  assert.notEqual(absolute, README);
  assert.deepEqual(readmeProblems(contract(), swift(), absolute, repository), []);
  assert.deepEqual(readmeProblems(contract(), swift(), absolute.replaceAll(repository, 'https://example.com/other'), repository), [
    "README.md doesn't link CHANGELOG.md",
    "README.md doesn't link SECURITY.md",
  ]);
});

test("D3: a block in the edition's language needs a marker its harness runs", () => {
  const held = '<!-- snippet: sort -->\n```swift\nlet x = 1\n```\n<!-- capture: docs/output/sort.txt -->\n```text\nfailed\n```\n';
  assert.deepEqual(heldProblems(swift(), held), []);
  const manifest = '<!-- lines of snippet: install-manifest -->\n```swift\n.product(name: "Proptastic", package: "proptastic-swift"),\n```\n';
  assert.deepEqual(heldProblems(swift(), manifest), [], "a few lines of a snippet, as a manifest's dependency is");
  assert.deepEqual(heldProblems(swift(), 'Try:\n\n```swift\nlet x = 1\n```\n\n```sh\nswift test\n```\n'), [
    "README.md line 3: a swift block with no <!-- snippet: … --> or <!-- capture: … --> marker above it for the `docs` package's tests to run",
  ]);
});

test("D4: CONTRIBUTING's headings in the contract's order, an edition's own between them", () => {
  const wanted = contract().docs.requirements.find((r) => r.id === 'D4').headings;
  const page = (titles) => titles.map((title) => `## ${title}\n`).join('\n');
  assert.deepEqual(contributingProblems(contract(), page([wanted[0], wanted[1], 'Warnings are errors', ...wanted.slice(2)])), []);
  assert.deepEqual(contributingProblems(contract(), page(wanted.slice(1))), ['CONTRIBUTING.md has no heading "Reporting a bug or asking for something"']);
  assert.match(contributingProblems(contract(), page([wanted[1], wanted[0], ...wanted.slice(2)]))[0], /aren't in the contract's order/);
});

test('D5: the latest release tag has its section on main, and Unreleased is there', () => {
  assert.equal(latest(['v1.2.0', 'v1.10.0', 'v1.9.3', 'spike/x', 'v2.0.0-rc1', '']), '1.10.0');
  assert.equal(latest([]), undefined);
  const changelog = '# Changes\n\n## Unreleased\n\n## 1.2.1 (2026-12-18)\n\n## 1.2.0 (12 Dec 2026)\n';
  assert.deepEqual(changelogProblems(changelog, '1.2.1'), []);
  assert.deepEqual(changelogProblems(changelog, '1.2.0'), []);
  assert.deepEqual(changelogProblems(changelog.replace('## 1.2.1 (2026-12-18)\n\n', ''), '1.2.1'), [
    'CHANGELOG.md has no "## 1.2.1 (<date>)" section, though 1.2.1 is released: merge the release\'s changelog back to main',
  ]);
  assert.deepEqual(changelogProblems('## 1.2.1 (2026-12-18)\n', undefined), [
    'CHANGELOG.md has no "## Unreleased" section',
    'the repository has no release tag to check CHANGELOG.md against: fetch its tags, or give --latest',
  ]);
});

test("D6: the lint's setting and the reference build, where the edition's block names them", () => {
  const files = { '.swift-format': '{ "AllPublicDeclarationsHaveDocumentation": true }', '.github/workflows/ci.yml': 'swift package generate-documentation --warnings-as-errors' };
  assert.deepEqual(lintProblems(swift(), (file) => files[file]), []);
  assert.deepEqual(lintProblems(swift(), (file) => (file === '.swift-format' ? files[file] : 'swift test')), [
    ".github/workflows/ci.yml doesn't have generate-documentation (docs.referenceBuild)",
    ".github/workflows/ci.yml doesn't have --warnings-as-errors (docs.referenceBuild)",
  ]);
  const java = contract().editions.java.docs;
  const javaBuild = 'mainClass = "io.proptastic.docs.DocComments"\naddBooleanOption("Xwerror", true)';
  assert.deepEqual(lintProblems(java, () => javaBuild), [
    "build.gradle.kts doesn't have tasks.check { dependsOn(checkDocComments) } (docs.lint)",
  ]);
  const lacking = { lint: { file: 'build.gradle.kts', has: ['Xdoclint:all'], lacks: 'Xdoclint:all,-missing' }, referenceBuild: java.referenceBuild };
  assert.deepEqual(lintProblems(lacking, () => 'addBooleanOption("Xdoclint:all,-missing", true)\naddBooleanOption("Xwerror", true)'), [
    'build.gradle.kts has Xdoclint:all,-missing, which docs.lint says it lacks',
  ]);
  assert.deepEqual(lintProblems(java, () => undefined), ["there's no build.gradle.kts, where docs.lint is", "there's no build.gradle.kts, where docs.referenceBuild is"]);
});

test('an implemented requirement that fails fails the check; a pending one is listed', () => {
  const found = { D1: ["there's no SECURITY.md"], D2: ['README.md has no heading "Install"'], D3: [], D4: [], D5: [], D6: [] };
  // The contract's own entries move as cards land, so the ones read here are written here.
  const pending = contract();
  const implemented = { state: 'implemented', prs: ['proptastic/proptastic-swift#1'] };
  const adoption = pending.editions.swift.adoption;
  Object.assign(adoption, { D1: implemented, D3: implemented, D4: implemented, D5: implemented, D6: implemented });
  adoption.D2 = { state: 'pending', cards: ['DP6'], target: '1.3.0' };
  adoption.D7 = { state: 'pending', cards: ['DP6'], target: '1.3.0' };
  const { lines, failed } = verdict(pending, 'swift', found);
  assert.equal(failed, true);
  assert.ok(lines.includes("docs-check: D1 is implemented, but there's no SECURITY.md"));
  assert.ok(lines.includes('docs-check: D2 is pending for 1.3.0 (DP6): README.md has no heading "Install"'));
  assert.ok(lines.includes('docs-check: D3 holds'));
  assert.ok(lines.includes('docs-check: D7 is pending for 1.3.0, checked elsewhere'));
  const held = verdict(pending, 'swift', { ...found, D1: [] });
  assert.equal(held.failed, false);
  assert.ok(held.lines.includes('docs-check: D1 holds'));
  assert.ok(held.lines.includes('docs-check: D2 is pending for 1.3.0 (DP6): README.md has no heading "Install"'));
  adoption.D2 = implemented;
  const checked = verdict(pending, 'swift', { ...found, D1: [] });
  assert.equal(checked.failed, true);
  assert.ok(checked.lines.includes('docs-check: D2 is implemented, but README.md has no heading "Install"'));
});

test('an edition with no entry for a requirement fails', () => {
  const missing = contract();
  delete missing.editions.rust.adoption.D4;
  const { lines, failed } = verdict(missing, 'rust', { D1: [], D2: [], D3: [], D4: [], D5: [], D6: [] });
  assert.equal(failed, true);
  assert.ok(lines.includes('docs-check: rust has no adoption entry for D4: add it to editions.rust.adoption'));
});

test('the Java edition, this repository, holds what its adoption says', () => {
  const version = /^version = "(?<version>[^"]+)"$/m.exec(readFileSync(new URL('../build.gradle.kts', import.meta.url), 'utf8')).groups.version;
  const { lines, failed } = verdict(contract(), 'java', check(contract(), 'java', repository(ROOT, version)));
  assert.equal(failed, false, lines.join('\n'));
});
