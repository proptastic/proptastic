import assert from 'node:assert/strict';
import { test } from 'node:test';
import { checkPage } from './check-new-in.mjs';
import { arrivals, naming, surface, unreleased } from '../src/lib/released.mjs';

const EDITIONS = [
  { id: 'java', label: 'Java' },
  { id: 'swift', label: 'Swift' },
];

/** A contract with the words, settings and decisions given, and Swift's pending `zones`. */
const contract = ({ words = ['forAll'], settings = ['PROPTASTIC_TRIES'], decisions = 2, zones = 'pending' } = {}) => ({
  words: words.map((word) => ({ word, on: 'function', concept: '' })),
  types: [],
  settings: { variables: settings.map((variable) => ({ variable })) },
  decisions: Array.from({ length: decisions }, (_, index) => ({ id: index + 1, rule: '' })),
  differences: [{ id: 'S21', kind: 'pending', editions: ['swift'], items: ['word:zones'] }],
  editions: {
    java: {},
    swift: { adoption: { S21: zones === 'pending' ? { state: 'pending', target: '1.4.0' } : { state: 'implemented' } } },
  },
});

/** Each edition released at `old`'s contract. */
const releasedAt = (old) => ({
  java: { release: '1.2.0', surface: surface(old, 'java') },
  swift: { release: '1.2.0', surface: surface(old, 'swift') },
});

const context = (now, old) => ({ contract: now, released: releasedAt(old), editions: EDITIONS, next: '1.3.0' });

test('a setting main has and the release lacks comes in the next release, in every edition', () => {
  const now = contract({ settings: ['PROPTASTIC_TRIES', 'PROPTASTIC_SKIP'] });
  const due = arrivals('setting:PROPTASTIC_SKIP', context(now, contract()));
  assert.deepEqual(
    due.map(({ edition, release, latest }) => [edition, release, latest]),
    [
      ['java', '1.3.0', '1.2.0'],
      ['swift', '1.3.0', '1.2.0'],
    ],
  );
});

test('what the release has needs no badge, and a decision is in up to the last', () => {
  const now = contract({ decisions: 3 });
  assert.deepEqual(arrivals('setting:PROPTASTIC_TRIES', context(now, contract())), []);
  assert.deepEqual(arrivals('decision:2', context(now, contract())), []);
  assert.equal(arrivals('decision:3', context(now, contract())).length, 2);
});

test('a word one edition has pending comes in the release its difference plans, in that edition alone', () => {
  const now = contract({ words: ['forAll', 'zones'] });
  const due = unreleased(context(now, now));
  assert.deepEqual(
    due.get('word:zones').map(({ edition, release }) => [edition, release]),
    [['swift', '1.4.0']],
  );
});

test('once an edition implements a pending word, it comes in the next release', () => {
  const old = contract({ words: ['forAll', 'zones'] });
  const now = contract({ words: ['forAll', 'zones'], zones: 'implemented' });
  assert.deepEqual(
    arrivals('word:zones', context(now, old)).map(({ edition, release }) => [edition, release]),
    [['swift', '1.3.0']],
  );
});

test('once the release has it, the badge has nothing to show', () => {
  const now = contract({ words: ['forAll', 'zones'], zones: 'implemented' });
  assert.deepEqual(arrivals('word:zones', context(now, now)), []);
});

test('an edition with no release yet gets no badges', () => {
  const now = contract({ settings: ['PROPTASTIC_TRIES', 'PROPTASTIC_SKIP'] });
  const released = { java: releasedAt(contract()).java };
  assert.deepEqual(
    arrivals('setting:PROPTASTIC_SKIP', { contract: now, released, editions: EDITIONS, next: '1.3.0' }).map(({ edition }) => edition),
    ['java'],
  );
});

test('a page names a word called or in code, in either casing, a setting, and a decision', () => {
  assert.ok(naming('word:inBase64').test('forAll(bytes().inBase64())'));
  assert.ok(naming('word:inBase64').test('bytes().in_base64()'));
  assert.ok(naming('word:zones').test('region zones, `zones`, are'));
  assert.ok(naming('word:zones').test('see <Word name="zones" />'));
  assert.ok(!naming('word:zones').test('region zones are'));
  assert.ok(!naming('word:zones').test('inZones(offsets())'));
  assert.ok(naming('setting:PROPTASTIC_LOG').test('`PROPTASTIC_LOG=on`'));
  assert.ok(!naming('setting:PROPTASTIC_LOG').test('PROPTASTIC_LOGS'));
  assert.ok(naming('decision:179').test('decisions 178 and 179'));
  assert.ok(!naming('decision:17').test('decision 179'));
});

const due = new Map([['setting:PROPTASTIC_SKIP', [{ edition: 'java', label: 'Java', release: '1.3.0', latest: '1.2.0' }]]]);
const known = new Set(['setting:PROPTASTIC_SKIP', 'setting:PROPTASTIC_TRIES']);

test('a page that names an unreleased item with no badge fails, naming the line', () => {
  const { problems } = checkPage('Set it.\n`PROPTASTIC_SKIP` chooses.\n', due, known);
  assert.deepEqual(problems, [
    'line 2: names setting:PROPTASTIC_SKIP, which Java 1.2.0 (it comes in 1.3.0) hasn\'t got: put <NewIn item="setting:PROPTASTIC_SKIP" /> beside it',
  ]);
});

test('a page with the badge passes', () => {
  const page = '`PROPTASTIC_SKIP` <NewIn item="setting:PROPTASTIC_SKIP" /> chooses.\n';
  assert.deepEqual(checkPage(page, due, known), { problems: [], stale: [] });
});

test('a badge whose item every release has is listed, and one naming nothing fails', () => {
  const page = '<NewIn item="setting:PROPTASTIC_TRIES" />\n<NewIn item="setting:PROPTASTIC_NONE" />\n';
  assert.deepEqual(checkPage(page, due, known), {
    problems: ['<NewIn item="setting:PROPTASTIC_NONE" /> names no word, type, setting or decision of the contract\'s'],
    stale: ['setting:PROPTASTIC_TRIES'],
  });
});

test("a page whose own code has the word's name needs no badge for it", () => {
  const page = 'Set it.\n`PROPTASTIC_SKIP` chooses.\n';
  assert.deepEqual(checkPage(page, due, known, new Set(['setting:PROPTASTIC_SKIP'])), { problems: [], stale: [] });
});
