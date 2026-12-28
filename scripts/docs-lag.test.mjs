import assert from 'node:assert/strict';
import { test } from 'node:test';
import { lag, report, servedAt, version } from './docs-lag.mjs';

const REFERENCES = {
  java: 'https://javadoc.io/doc/io.proptastic/proptastic/{version}',
  rust: 'https://docs.rs/proptastic/{version}/proptastic/',
  swift: 'https://swiftpackageindex.com/proptastic/proptastic-swift/v{version}/documentation/proptastic',
};

const editions = (states) =>
  Object.fromEntries(
    Object.entries(states).map(([edition, state]) => [
      edition,
      { docs: { reference: REFERENCES[edition] }, adoption: { D7: state === 'implemented' ? { state } : { state, cards: ['DP6'] } } },
    ]),
  );

const LATEST = {
  java: { tag: 'v1.2.0', date: '2026-12-12T10:00:00Z' },
  rust: { tag: 'v1.2.1', date: '2026-12-18T15:37:02Z' },
};

const CAUGHT_UP = {
  released: { java: { release: '1.2.0' }, rust: { release: '1.2.1' } },
  pins: { 'rust/pin.json': { edition: 'rust', commit: 'a'.repeat(40), date: '2026-12-18T20:00:00Z' } },
  latest: LATEST,
  editions: editions({ java: 'implemented', rust: 'implemented' }),
  serves: {
    'https://javadoc.io/static/io.proptastic/proptastic/1.2.0/index.html': true,
    'https://docs.rs/proptastic/1.2.1/proptastic/': true,
  },
};

test('a tag is its version without the v', () => {
  assert.equal(version('v1.2.1'), '1.2.1');
  assert.equal(version('1.2.0'), '1.2.0');
});

test("javadoc.io is asked for the release's own index, as its page for any version answers 200", () => {
  assert.equal(servedAt(REFERENCES.java, '1.2.0'), 'https://javadoc.io/static/io.proptastic/proptastic/1.2.0/index.html');
  assert.equal(servedAt(REFERENCES.rust, '1.2.1'), 'https://docs.rs/proptastic/1.2.1/proptastic/');
});

test('nothing lags when released.json, the pins and the references follow the latest tags', () => {
  assert.deepEqual(lag(CAUGHT_UP), { findings: [], pending: [] });
  assert.equal(report({ findings: [], pending: [] }), 'Nothing lags.\n');
});

test('released.json behind a tag lags', () => {
  const { findings } = lag({ ...CAUGHT_UP, released: { ...CAUGHT_UP.released, rust: { release: '1.2.0' } } });
  assert.deepEqual(findings, ["released.json says rust's latest release is 1.2.0, but its latest tag is v1.2.1: run `node scripts/released.mjs rust`."]);
});

test('a pin taken before the latest release lags', () => {
  const pins = { 'cli/pin.json': { edition: 'rust', commit: 'cef4f84fc00155359b82e9b745fba2e08882694a', date: '2026-12-17T21:34:36Z' } };
  assert.deepEqual(lag({ ...CAUGHT_UP, pins }).findings, [
    "docs/src/data/cli/pin.json pins cef4f84 of 2026-12-17, before rust's v1.2.1 of 2026-12-18: pin it again.",
  ]);
});

test("a published reference that doesn't serve lags; a pending one is listed, not counted", () => {
  const found = lag({
    ...CAUGHT_UP,
    latest: { ...LATEST, swift: { tag: 'v1.2.1', date: '2026-12-18T15:19:08Z' } },
    released: { ...CAUGHT_UP.released, swift: { release: '1.2.1' } },
    editions: editions({ java: 'implemented', rust: 'implemented', swift: 'pending' }),
    serves: { ...CAUGHT_UP.serves, 'https://docs.rs/proptastic/1.2.1/proptastic/': false },
  });
  assert.deepEqual(found.findings, ["rust's API reference for v1.2.1 doesn't serve: https://docs.rs/proptastic/1.2.1/proptastic/"]);
  assert.deepEqual(found.pending, [
    "swift's API reference for v1.2.1 is pending in the contract (DP6), so it isn't checked: https://swiftpackageindex.com/proptastic/proptastic-swift/v1.2.1/documentation/proptastic",
  ]);
  assert.match(report(found), /^The docs lag behind a release:\n\n- rust's API reference[^\n]*\n\nNot checked:\n\n- swift's/);
});
