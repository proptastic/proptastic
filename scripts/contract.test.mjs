// Tests for contract.mjs: node --test scripts/contract.test.mjs
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { compareVersions, load, owed, problems, releaseProblems } from './contract.mjs';

const contract = () => load();

/** The contract with a Swift edition that has joined: bindings and an adoption of its own. */
function withSwift() {
  const joined = contract();
  const bindings = Object.fromEntries(Object.keys(joined.editions.java.bindings).map((name) => [name, 'its way']));
  const adoption = Object.fromEntries(owed(joined, 'swift').map((id) => [id, { state: 'pending', cards: ['SW1'], target: '1.5.0' }]));
  const docs = { ...joined.editions.java.docs, label: 'Swift', language: 'swift' };
  joined.editions.swift = { name: 'Swift', status: 'pending', bindings, docs, adoption };
  return joined;
}

test('the contract as it is has no problem', () => {
  assert.deepEqual(problems(contract()), []);
});

test('a new edition joins with blocks of its own, editing nothing shared', () => {
  const joined = withSwift();
  assert.deepEqual(problems(joined), []);
  assert.ok(owed(joined, 'swift').includes('S1'), 'its own differences are owed');
  assert.ok(!owed(joined, 'swift').includes('R1'), "another edition's aren't");
  assert.ok(owed(joined, 'swift').includes('C1'), 'every scenario is owed');
});

test('a retired difference is owed by no edition, and says when and why', () => {
  const joined = withSwift();
  const s1 = joined.differences.find((d) => d.id === 'S1');
  s1.retired = '14 Dec 2026: the editions came to agree';
  assert.ok(!owed(joined, 'swift').includes('S1'), "a retired difference isn't owed");
  assert.deepEqual(problems(joined), ["editions.swift.adoption has S1, which isn't a difference it binds, a scenario or a docs requirement"]);
  delete joined.editions.swift.adoption.S1;
  assert.deepEqual(problems(joined), []);
  s1.retired = ' ';
  assert.deepEqual(problems(joined), ['the difference S1 is retired: say when and why']);
});

/** The contract with Swift as it was before it joined: planned, with no bindings and no adoption. */
function withSwiftPlanned() {
  const planned = contract();
  planned.editions.swift = { name: 'Swift', status: 'planned' };
  return planned;
}

test('a planned edition has no adoption', () => {
  const planned = withSwiftPlanned();
  assert.deepEqual(problems(planned), []);
  planned.editions.swift.adoption = {};
  assert.deepEqual(problems(planned), ['swift is planned, so it has no adoption yet']);
});

test('Swift is kept from 1.2.0: each binding and scenario done, or pending for a later release', () => {
  const swift = contract().editions.swift;
  assert.equal(swift.status, 'kept');
  assert.deepEqual(Object.keys(swift.bindings), Object.keys(contract().editions.java.bindings));
  assert.deepEqual(Object.keys(swift.adoption), owed(contract(), 'swift'));
  const entries = Object.values(swift.adoption);
  const pending = entries.filter((entry) => entry.state === 'pending');
  // 1.3.1: D7, the reference the Swift Package Index builds only once 1.3.0 is
  // out, so it can't be asked of 1.3.0 itself. 1.4.0: S35, decided since.
  assert.ok(pending.every((entry) => ['1.3.1', '1.4.0'].includes(entry.target)));
  assert.ok(entries.filter((entry) => entry.state === 'implemented').every((entry) => entry.prs.length > 0));
  assert.equal(releaseProblems(contract(), 'swift', '1.2.0').length, 0);
  assert.equal(releaseProblems(contract(), 'swift', '1.3.0').length, 0);
  assert.equal(releaseProblems(contract(), 'swift', '1.4.0').length, pending.length);
});

test('every owed id has an entry, and no other', () => {
  const joined = withSwift();
  delete joined.editions.swift.adoption.E1;
  joined.editions.swift.adoption.R1 = { state: 'pending', cards: ['SW1'], target: '1.5.0' };
  assert.deepEqual(problems(joined), [
    "swift doesn't say how far E1 is: add it to editions.swift.adoption",
    "editions.swift.adoption has R1, which isn't a difference it binds, a scenario or a docs requirement",
  ]);
});

test('an implemented entry says what made it true, and nothing pending', () => {
  const joined = withSwift();
  joined.editions.swift.adoption.E1 = { state: 'implemented' };
  joined.editions.swift.adoption.E2 = { state: 'implemented', prs: ['#3'], target: '1.5.0' };
  joined.editions.swift.adoption.E3 = { state: 'implemented', prs: ['proptastic/proptastic-swift#3'] };
  joined.editions.swift.adoption.E4 = { state: 'implemented', since: '1.5.0' };
  assert.deepEqual(problems(joined), [
    "swift's E1 is implemented: name the pull requests that made it true (prs) or the release it shipped in (since)",
    "swift's E2's prs must each be owner/repo#N",
    "swift's E2 is implemented, so it has no target",
  ]);
});

test('a pending entry names its cards and target', () => {
  const joined = withSwift();
  joined.editions.swift.adoption.E1 = { state: 'pending', cards: [], target: 'soon' };
  joined.editions.swift.adoption.E2 = { state: 'done' };
  joined.editions.swift.adoption.E3 = { state: 'pending', cards: ['SW2'], target: '1.5.0', left: 'the manifest', prs: ['proptastic/proptastic-swift#1'] };
  assert.deepEqual(problems(joined), [
    "swift's E1 is pending: name the cards that will make it true",
    "swift's E1 is pending: give it a target release, X.Y.Z",
    'swift\'s E2\'s state is "done", not implemented or pending',
  ]);
});

test('a scenario has its words and its report, and an id of its own', () => {
  const broken = contract();
  broken.conformance.scenarios.push({ id: 'E1', summary: 'x', draws: 'integers()', check: '', report: [] });
  assert.deepEqual(problems(broken), [
    "the scenario id E1 is a difference's too",
    'the scenario E1 has no check',
    "the scenario E1's report must be its lines, at least one",
  ]);
});

test('a new scenario is owed by every edition with an adoption', () => {
  const grown = contract();
  grown.conformance.scenarios.push({ id: 'C99', summary: 'x', draws: 'integers()', check: 'y', report: ['z'] });
  assert.deepEqual(problems(grown), [
    "java doesn't say how far C99 is: add it to editions.java.adoption",
    "rust doesn't say how far C99 is: add it to editions.rust.adoption",
    "swift doesn't say how far C99 is: add it to editions.swift.adoption",
    "csharp doesn't say how far C99 is: add it to editions.csharp.adoption",
  ]);
});

test('no edition releases with an entry pending for that release or an earlier one', () => {
  const joined = withSwift();
  for (const id of Object.keys(joined.editions.swift.adoption)) joined.editions.swift.adoption[id] = { state: 'implemented', since: '1.5.0' };
  joined.editions.swift.adoption.E1 = { state: 'pending', cards: ['SW1'], target: '1.5.0' };
  joined.editions.swift.adoption.E2 = { state: 'pending', cards: ['SW2'], target: '1.4.0' };
  joined.editions.swift.adoption.E3 = { state: 'pending', cards: ['SW3'], target: '1.6.0' };
  assert.deepEqual(releaseProblems(joined, 'swift', '1.5.0'), [
    'E1 is pending for swift, planned for 1.5.0 (SW1): finish it, or give it a target after 1.5.0 and say why',
    'E2 is pending for swift, planned for 1.4.0 (SW2): finish it, or give it a target after 1.5.0 and say why',
  ]);
  assert.deepEqual(releaseProblems(joined, 'swift', '1.4.0'), [
    'E2 is pending for swift, planned for 1.4.0 (SW2): finish it, or give it a target after 1.4.0 and say why',
  ]);
});

test('Java releases, and an edition without an adoption has nothing to release', () => {
  assert.deepEqual(releaseProblems(contract(), 'java', '1.0.1'), []);
  assert.deepEqual(releaseProblems(withSwiftPlanned(), 'swift', '1.0.1'), ['swift has no adoption, so it has nothing to release']);
  assert.deepEqual(releaseProblems(contract(), 'kotlin', '1.0.1'), ['the contract has no edition kotlin']);
});

test('versions compare by number, not text', () => {
  assert.equal(compareVersions('1.10.0', '1.9.0'), 1);
  assert.equal(compareVersions('1.1.0', '1.1.0'), 0);
  assert.equal(compareVersions('0.9.9', '1.0.0'), -1);
});

test('every kept edition owes every docs requirement, after its differences and scenarios', () => {
  const ids = contract().docs.requirements.map((r) => r.id);
  assert.deepEqual(ids, ['D1', 'D2', 'D3', 'D4', 'D5', 'D6', 'D7', 'D8', 'D9', 'D10']);
  for (const edition of ['java', 'rust', 'swift']) assert.deepEqual(owed(contract(), edition).slice(-ids.length), ids);
});

test("a docs requirement has an id of its own, and what docs-check reads", () => {
  const broken = contract();
  broken.docs.requirements.push({ id: 'C1', title: 'x', summary: ' ' }, { id: 'D1', title: 'again', summary: 'again', files: [] });
  delete broken.docs.requirements.find((r) => r.id === 'D4').headings;
  for (const edition of ['java', 'rust', 'swift']) {
    for (const id of ['C1', 'D1']) broken.editions[edition].adoption[id] ??= { state: 'pending', cards: ['DP1'], target: '1.3.0' };
  }
  assert.deepEqual(problems(broken), [
    'the docs requirement "C1" needs an id D1, D2 and on',
    "the docs requirement id C1 is a difference's or a scenario's too",
    'the docs requirement C1 has no summary',
    'the docs requirement id D1 is used twice',
    "the docs requirement D1's files must each be a string, at least one",
    'the docs requirement D4 has no headings, which docs-check reads',
  ]);
});

test("each edition's docs block says what docs-check reads", () => {
  const broken = contract();
  delete broken.editions.rust.docs;
  broken.editions.swift.docs = { ...broken.editions.swift.docs, label: '', reference: 'http://x', lint: { file: '.swift-format', has: [] } };
  assert.deepEqual(problems(broken), [
    'rust has no docs block: add editions.rust.docs',
    "swift's docs block has no label",
    "swift's docs.reference must be an https URL",
    "swift's docs.reference must say where {version} goes",
    "swift's docs.lint must name a file and what it has",
  ]);
});

test('a docs requirement pending for a release stops it, as any entry does', () => {
  // The contract's own entries move as cards land, so both kinds are written here.
  const pending = contract();
  pending.editions.java.adoption = {
    D1: { state: 'implemented', prs: ['proptastic/proptastic#1'] },
    D6: { state: 'pending', cards: ['DP4'], target: '1.3.0' },
  };
  assert.deepEqual(releaseProblems(pending, 'java', '1.3.0'), [
    'D6 is pending for java, planned for 1.3.0 (DP4): finish it, or give it a target after 1.3.0 and say why',
  ]);
  assert.deepEqual(releaseProblems(pending, 'java', '1.2.1'), []);
});

test("C#, pending, binds every difference, and its first release waits on what's left", () => {
  const contract = load();
  const csharp = contract.editions.csharp;
  assert.equal(csharp.status, 'pending');
  assert.deepEqual(Object.keys(csharp.bindings).sort(), Object.keys(contract.editions.java.bindings).sort());
  const waiting = releaseProblems(contract, 'csharp', '1.4.0');
  const pending = Object.values(csharp.adoption).filter(({ state }) => state === 'pending');
  assert.equal(waiting.length, pending.length);
  assert.ok(waiting.every((problem) => /\(CS\d\b/.test(problem)), 'each names its card');
});
