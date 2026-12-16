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
  joined.editions.swift = { name: 'Swift', status: 'pending', bindings, adoption };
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
  assert.deepEqual(problems(joined), ["editions.swift.adoption has S1, which isn't a difference it binds or a scenario"]);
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

test('Swift is on its way: each binding and scenario done, or pending for its first release or the next', () => {
  const swift = contract().editions.swift;
  assert.equal(swift.status, 'pending');
  assert.deepEqual(Object.keys(swift.bindings), Object.keys(contract().editions.java.bindings));
  assert.deepEqual(Object.keys(swift.adoption), owed(contract(), 'swift'));
  const entries = Object.values(swift.adoption);
  const pending = entries.filter((entry) => entry.state === 'pending');
  // 1.3.0: SW7's words, which Brian left out of 1.2.0 (16 Dec).
  assert.ok(pending.every((entry) => ['1.2.0', '1.3.0'].includes(entry.target)));
  assert.ok(entries.filter((entry) => entry.state === 'implemented').every((entry) => entry.prs.length > 0));
  const first = pending.filter((entry) => entry.target === '1.2.0');
  assert.ok(first.length < pending.length);
  assert.equal(releaseProblems(contract(), 'swift', '1.2.0').length, first.length);
  assert.equal(releaseProblems(contract(), 'swift', '1.3.0').length, pending.length);
});

test('every owed id has an entry, and no other', () => {
  const joined = withSwift();
  delete joined.editions.swift.adoption.E1;
  joined.editions.swift.adoption.R1 = { state: 'pending', cards: ['SW1'], target: '1.5.0' };
  assert.deepEqual(problems(joined), [
    "swift doesn't say how far E1 is: add it to editions.swift.adoption",
    "editions.swift.adoption has R1, which isn't a difference it binds or a scenario",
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
