import assert from 'node:assert/strict';
import { test } from 'node:test';
import { checkPage, checkWording, deferredSlices, unreleasedEditions } from './check-editions.mjs';

const TWO = [
  { id: 'java', label: 'Java' },
  { id: 'rust', label: 'Rust' },
];
const THREE = [...TWO, { id: 'swift', label: 'Swift' }];

const java = '{/* snippet: sort */}\n```java\nvoid sort() {}\n```\n';

const tabs = (rust) =>
  `<EditionTabs>\n<div slot="java">\n\n${java}\n</div>\n<div slot="rust">\n\n${rust}\n\n</div>\n</EditionTabs>\n`;

test('a java block with no rust side fails', () => {
  assert.deepEqual(checkPage(java, TWO).problems, ['line 1: snippet sort has no rust side: put it in <EditionTabs>']);
});

test('a java block with a written rust side passes', () => {
  assert.deepEqual(checkPage(tabs('<RustSnippet name="sort" />'), TWO), { problems: [], coming: [] });
});

test('a coming rust side passes and is listed with its slice', () => {
  const { problems, coming } = checkPage(tabs('<Coming edition="rust" slice="RD3" />'), TWO);
  assert.deepEqual(problems, []);
  assert.deepEqual(coming, [{ edition: 'rust', slice: 'RD3', line: 12, page: false }]);
});

test('an empty side fails', () => {
  assert.match(checkPage(tabs(''), TWO).problems[0], /rust side is empty/);
});

test('a third edition needs its own side in every tab group', () => {
  assert.deepEqual(checkPage(tabs('<Coming edition="rust" slice="RD3" />'), THREE).problems, [
    'line 1: the tabs have no swift side: <div slot="swift">',
  ]);
});

test('a page marked as a whole covers its blocks', () => {
  const page = `<Coming edition="rust" slice="RD8" page />\n\n${java}`;
  const { problems, coming } = checkPage(page, TWO);
  assert.deepEqual(problems, []);
  assert.equal(coming[0].page, true);
});

test('a part only java has needs no other side', () => {
  const page = `<EditionOnly edition="java" why="Kotlin">\n\n${java}\n</EditionOnly>\n`;
  assert.deepEqual(checkPage(page, TWO).problems, []);
});

test('a TLA+ spec and TLC output are every edition\'s', () => {
  const page = '{/* snippet: spec */}\n```tla\n---- MODULE M ----\n```\n\n{/* capture: models/tla/x.txt */}\n```text\nok\n```\n';
  assert.deepEqual(checkPage(page, TWO).problems, []);
});

test('a TLC config is every edition\'s', () => {
  const page = '{/* snippet: config */}\n```tlc-cfg title="m.cfg"\nSPECIFICATION Spec\n```\n';
  assert.deepEqual(checkPage(page, TWO).problems, []);
});

test('a checked block on the rust side is the rust side\'s own', () => {
  const capture = '{/* capture: ci/rust.yml */}\n```yaml\nrun: cargo test\n```\n';
  const page = `<EditionTabs>\n<div slot="java">\n\n${java}\n</div>\n<div slot="rust">\n\n${capture}\n</div>\n</EditionTabs>\n`;
  assert.deepEqual(checkPage(page, TWO).problems, []);
});

test('a slice the contract defers past the release is deferred', () => {
  const contract = {
    editions: {
      rust: {
        bindings: {
          paths: 'Pending (1.2.0, LD8): a feature `paths`',
          character: 'Pending (LD5): `char`',
          valueTypes: 'Pending (1.1.0, PD7): features',
          done: 'Written: `char`',
        },
      },
    },
  };
  assert.deepEqual([...deferredSlices(contract, '1.1.0')], [['rust LD8', '1.2.0']]);
  assert.deepEqual([...deferredSlices(contract, '1.2.0')], []);
  assert.deepEqual([...deferredSlices(contract, '1.1.9')], [['rust LD8', '1.2.0']]);
});

const sides = (java, rust) =>
  `<EditionTabs>\n<div slot="java">\n\n${java}\n\n</div>\n<div slot="rust">\n\n${rust}\n\n</div>\n</EditionTabs>\n`;

test('a side that says what it does passes', () => {
  assert.deepEqual(checkWording(sides('It wraps round.', 'A debug build panics, as `move` is a word Rust keeps.'), TWO), []);
});

test('a side that names another edition fails', () => {
  assert.deepEqual(checkWording(sides('It wraps round.', 'It panics, where Java wraps.'), TWO), [
    'line 9: the rust side names Java: say what it does, without the other edition',
  ]);
});

test('a side that calls itself the Rust edition, or opens In Rust, fails', () => {
  const problems = checkWording(sides('It wraps round.', 'In Rust, it panics.\n\nThe Rust edition panics.'), TWO);
  assert.equal(problems.length, 2);
  assert.match(problems[0], /^line 9: the rust side says "Rust"/);
});

test('an EditionOnly part reads on its own too', () => {
  const page = '<EditionOnly edition="java" why="the JVM\'s">\n\nUnlike Rust, it wraps.\n\n</EditionOnly>\n';
  assert.match(checkWording(page, TWO)[0], /the java side names Rust/);
});

test('shared prose that says in Java fails, and code and links are not prose', () => {
  const page = 'It wraps in Java.\n\nThe Rust edition panics.\n\nSee [it](https://x/in Rust) and `in Rust`.\n';
  assert.deepEqual(checkWording(page, TWO), [
    'line 1: shared prose names Java: say it for every reader, or put it in the tabs',
    'line 3: shared prose names Rust: say it for every reader, or put it in the tabs',
  ]);
});

test('an edition the contract does not keep yet is not released', () => {
  const contract = { editions: { java: { status: 'kept' }, rust: { status: 'kept' }, swift: { status: 'pending' } } };
  assert.deepEqual([...unreleasedEditions(contract)], ['swift']);
});

test('a page with no swift marker fails once swift is an edition', () => {
  const page = tabs('<Coming edition="rust" slice="RD3" />').replace('</EditionTabs>', '<div slot="swift">\n\n</div>\n</EditionTabs>');
  assert.match(checkPage(page, THREE).problems[0], /swift side is empty/);
});

test('a swift side awaiting its slice passes and is listed', () => {
  const page = tabs('<RustSnippet name="sort" />').replace('</EditionTabs>', '<div slot="swift">\n\n<Coming edition="swift" slice="SD3" />\n\n</div>\n</EditionTabs>');
  const { problems, coming } = checkPage(page, THREE);
  assert.deepEqual(problems, []);
  assert.deepEqual(coming.map(({ edition, slice }) => `${edition} ${slice}`), ['swift SD3']);
});

test("a slice an edition's adoption has pending for a later release is deferred", () => {
  const contract = {
    editions: {
      swift: {
        adoption: {
          S21: { state: 'pending', cards: ['SW7'], target: '1.3.0' },
          S24: { state: 'pending', cards: ['SW23', 'SW7b'], target: '1.4.0' },
          S25: { state: 'pending', cards: ['SW7b'], target: '1.3.0' },
          E1: { state: 'implemented', prs: ['proptastic/proptastic-swift#1'] },
        },
      },
    },
  };
  assert.deepEqual([...deferredSlices(contract, '1.2.1')], [['swift SW7', '1.3.0'], ['swift SW23', '1.4.0'], ['swift SW7b', '1.3.0']]);
  // SW7b is due in 1.3.0 by S25, so S24's later target doesn't defer it.
  assert.deepEqual([...deferredSlices(contract, '1.3.0')], [['swift SW23', '1.4.0']]);
  assert.deepEqual([...deferredSlices(contract, '1.4.0')], []);
});
