import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  casedWords,
  checkPage,
  checkParts,
  checkShared,
  checkWording,
  deferredSlices,
  pageEditions,
  pendingCards,
  unreleasedEditions, checkForeign } from './check-editions.mjs';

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

// D8: parts one edition has say why, by the contract; shared prose reads right for every edition.

const CONTRACT = {
  editions: {
    java: { status: 'kept', adoption: { D8: { state: 'implemented', prs: ['proptastic/proptastic#1'] } } },
    rust: {
      status: 'kept',
      adoption: { D8: { state: 'pending', cards: ['RL17b'], target: '1.3.0' } },
      bindings: { paths: 'Pending (1.4.0, LD8): a feature', done: 'Written: `char`' },
    },
    swift: { status: 'kept', adoption: { S6: { state: 'implemented', since: '1.2.0' } } },
  },
  differences: [
    { id: 'E3', each: true, binding: 'rerun' },
    { id: 'J4', kind: 'language', editions: ['java'] },
    { id: 'R36', kind: 'language', editions: ['rust'] },
    { id: 'S6', kind: 'language', editions: ['swift'] },
    { id: 'S23', kind: 'pending', editions: ['swift'], retired: '17 Dec 2026: read now' },
  ],
  words: [{ word: 'forAll' }, { word: 'check' }, { word: 'atMost' }],
};

const only = (attributes) => `<EditionOnly ${attributes}>\n\nWords.\n\n</EditionOnly>\n`;

test('a part one edition has names the difference that says why', () => {
  assert.deepEqual(checkParts(only('edition="java" difference="J4"'), CONTRACT, THREE), []);
  assert.deepEqual(checkParts(only('edition="swift" difference="E3"'), CONTRACT, THREE), []);
});

test('a part with no difference fails', () => {
  assert.deepEqual(checkParts(only('edition="java" why="the JVM\'s"'), CONTRACT, THREE), [
    'line 1: the java part names no difference: difference="…", the contract\'s difference that says why only java has it',
  ]);
});

test('a part naming an unknown, retired or other edition\'s difference fails', () => {
  assert.match(checkParts(only('edition="java" difference="J99"'), CONTRACT, THREE)[0], /J99, which isn't one of the contract's differences/);
  assert.match(checkParts(only('edition="swift" difference="S23"'), CONTRACT, THREE)[0], /S23, which the contract has retired: 17 Dec/);
  assert.match(checkParts(only('edition="java" difference="R36"'), CONTRACT, THREE)[0], /R36, which isn't about java/);
});

test('a part saying what an edition lacks may name the differences of every edition that has it', () => {
  assert.deepEqual(checkParts(only('edition="java" difference="R36 S6"'), CONTRACT, THREE), []);
  assert.match(checkParts(only('edition="java" difference="R36"'), CONTRACT, THREE)[0], /nor about every edition the part leaves out/);
});

test('an inline part is checked too', () => {
  const page = 'It is <EditionOnly edition="java" inline>a long</EditionOnly>.\n';
  assert.match(checkParts(page, CONTRACT, THREE)[0], /^line 1: the java part names no difference/);
});

test('a page marked as one edition\'s names its difference', () => {
  assert.deepEqual(pageEditions('---\ntitle: Kotlin\neditions: [java]\ndifference: J4\n---\n'), ['java']);
  assert.deepEqual(checkParts('---\ntitle: Kotlin\neditions: [java]\ndifference: J4\n---\n', CONTRACT, THREE), []);
  assert.deepEqual(checkParts('---\ntitle: Kotlin\neditions: [java]\n---\n', CONTRACT, THREE), [
    'line 1: the java page names no difference: difference="…", the contract\'s difference that says why only java has it',
  ]);
});

test('a coming side names a card the contract has pending for its edition', () => {
  assert.deepEqual([...pendingCards(CONTRACT, 'rust')].sort(), ['LD8', 'RL17b']);
  assert.deepEqual(checkParts('<Coming edition="rust" slice="RL17b" />\n<Coming edition="rust" slice="LD8" />\n', CONTRACT, THREE), []);
  assert.deepEqual(checkParts('<Coming edition="swift" slice="SW7" />\n', CONTRACT, THREE), [
    'line 1: the swift side coming with SW7 has no entry pending for it in the contract: add SW7 to the cards of the entry it makes true',
  ]);
});

test('a coming side of an edition the contract does not keep yet needs no card', () => {
  const contract = { ...CONTRACT, editions: { ...CONTRACT.editions, swift: { status: 'pending' } } };
  assert.deepEqual(checkParts('<Coming edition="swift" slice="SW7" />\n', contract, THREE), []);
});

const WORDS = casedWords(CONTRACT);
const TOOLED = [
  { id: 'java', label: 'Java', tools: ['Gradle', 'gradlew', 'JVM'] },
  { id: 'rust', label: 'Rust', tools: ['cargo', 'nextest'] },
  { id: 'swift', label: 'Swift', tools: ['SwiftPM', 'swift test'] },
];

test('the words one casing spells its own way are both forms of each', () => {
  assert.deepEqual([...WORDS], [['forAll', 'forAll'], ['for_all', 'forAll'], ['atMost', 'atMost'], ['at_most', 'atMost']]);
});

test('shared prose that spells a word one edition\'s way fails, in code or out', () => {
  const page = 'Call `forAll(…)` and then check.\n\nThen at_most it.\n';
  assert.deepEqual(checkShared(page, WORDS, TOOLED), [
    'line 1: shared prose spells forAll as one edition does: <Word name="forAll" />, or put it in the tabs',
    'line 3: shared prose spells at_most as one edition does: <Word name="atMost" />, or put it in the tabs',
  ]);
});

test('a word in a Word, a NewIn, a link target, the tabs or a part of one edition passes', () => {
  const page = [
    'Call <Word name="forAll" />, <NewIn item="word:atMost" />, as [it says](/guides/#forall-atmost).',
    '',
    only('edition="java" difference="J4"').replace('Words.', '`forAll`'),
    '<EditionTabs>',
    '<div slot="java">',
    '',
    '`forAll` with Gradle.',
    '',
    '</div>',
    '</EditionTabs>',
  ].join('\n');
  assert.deepEqual(checkShared(page, WORDS, TOOLED), []);
});

test('shared prose naming one edition\'s toolchain fails, every edition\'s passes', () => {
  assert.deepEqual(checkShared('Run it with Gradle\nas you would.\n\nOr `./gradlew test`.\n', WORDS, TOOLED), [
    'line 1: shared prose names Java\'s toolchain alone: name every edition\'s, or put it in the tabs',
    'line 4: shared prose names Java\'s toolchain alone: name every edition\'s, or put it in the tabs',
  ]);
  assert.deepEqual(checkShared('Gradle, cargo\nor SwiftPM runs it.\n', WORDS, TOOLED), []);
  assert.match(checkShared('Under nextest or `swift test`.\n', WORDS, TOOLED)[0], /names Rust and Swift's toolchain alone/);
});

test('a hand-written block and a tab\'s label are shared too', () => {
  assert.equal(checkShared('```sh\n./gradlew test\n```\n', WORDS, TOOLED).length, 1);
  assert.equal(checkShared('<Tabs>\n<TabItem label="Gradle">\n\nIt runs.\n\n</TabItem>\n</Tabs>\n', WORDS, TOOLED).length, 1);
});

test('a page marked as one edition\'s is not shared', () => {
  assert.deepEqual(checkShared('---\neditions: [java]\ndifference: J4\n---\n\nOn the JVM, `forAll`.\n', WORDS, TOOLED), []);
});

const DOTNET = [
  { id: 'java', label: 'Java' },
  { id: 'csharp', label: 'C#' },
  { id: 'fsharp', label: 'F#', of: 'csharp' },
];
const dotnet = (csharp, fsharp) =>
  ['<EditionTabs>', '<div slot="java">', 'words', '</div>', '<div slot="csharp">', csharp, '</div>']
    .concat(fsharp === undefined ? [] : ['<div slot="fsharp">', fsharp, '</div>'], ['</EditionTabs>'])
    .join('\n');
const inCSharp = (text) => checkPage(text, DOTNET, 'java', ['forAll', 'check', 'atMost', 'step', 'handle']).coming
    .filter(({ edition }) => edition === 'fsharp')
    .map(({ edition, line }) => `${edition} ${line}`);

test("F#'s side may be left out where C#'s has no C# in it", () => {
  assert.deepEqual(inCSharp(dotnet('`dotnet test` prints the test first.')), []);
  assert.deepEqual(checkPage(dotnet('`dotnet test`'), DOTNET, 'java').problems, []);
});

test("F#'s side is listed where the reader would see C#", () => {
  assert.deepEqual(inCSharp(dotnet('<CSharpSnippet name="sort" />')), ['fsharp 1']);
  assert.deepEqual(inCSharp(dotnet('<CSharpOutput name="sort/first" />')), ['fsharp 1']);
  assert.deepEqual(inCSharp(dotnet('`ForAll(…)` says which inputs.')), ['fsharp 1']);
  assert.deepEqual(inCSharp(dotnet('<Coming edition="csharp" slice="CS6" />')), ['fsharp 1']);
});

test("a pin of steps reads the same in both", () => {
  assert.deepEqual(inCSharp(dotnet('Its pin names each step, `Step("reserve", …)`, `Handle("account", 1)`.')), []);
  assert.deepEqual(inCSharp(dotnet('A step is added by `.Step("reserve", …)`.')), ['fsharp 1']);
});

test("F#'s own side counts once it has no C# left in it", () => {
  const csharp = '<CSharpSnippet name="sort" />';
  assert.deepEqual(inCSharp(dotnet(csharp, '<FSharpSnippet name="fsharp-sort" />')), []);
  assert.deepEqual(inCSharp(dotnet(csharp, '<CSharpOutput name="fsharp/sort/first" />')), []);
  assert.deepEqual(inCSharp(dotnet(csharp, '<FSharpSnippet name="fsharp-sort" />\n<CSharpOutput name="sort/first" />')), ['fsharp 1']);
  assert.match(checkPage(dotnet(csharp, ''), DOTNET, 'java').problems[0], /the tabs' fsharp side is empty/);
});

test("a part of C#'s alone is listed for F#, but for what says it isn't F#'s", () => {
  const only = (...inside) => ['<EditionOnly edition="csharp" difference="N9">', ...inside, '</EditionOnly>'].join('\n');
  const code = '<CSharpSnippet name="sort" />';
  assert.deepEqual(inCSharp(only(code)), ['fsharp 1']);
  assert.deepEqual(inCSharp(only(code).replace('"csharp"', '"csharp" except="fsharp"')), []);
  assert.deepEqual(inCSharp(only('words', '<EditionOnly edition="csharp" except="fsharp" difference="N9">', code, '</EditionOnly>')), []);
});

test('a side of C# or F# that names the other is a problem', () => {
  assert.match(checkWording(dotnet('words', "as C#'s is"), DOTNET)[0], /the fsharp side names C#/);
  assert.match(checkWording(dotnet('as in F# too', 'words'), DOTNET)[0], /the csharp side names F#/);
});

test('shared prose with what only some languages do is found, and its tabs and <Each> are not', () => {
  assert.equal(checkForeign('A form with `Integer.parseInt` reads it.').length, 1);
  assert.equal(checkForeign('Say `.map(n -> n * 100)`.').length, 1);
  assert.equal(checkForeign('## Joda-Time').length, 1);
  assert.equal(checkForeign('A `sync::Mutex` guards it.').length, 1);
  assert.deepEqual(checkForeign('An address, `fe80::1` or `2001:db8::1`; TLA+ says `[w1 \\|-> 1]`.'), []);
  assert.deepEqual(checkForeign('Say `.map(…)`.\n\n<EditionTabs>\n<div slot="java">\nA `ReentrantLock`.\n</div>\n</EditionTabs>'), []);
  assert.deepEqual(checkForeign('Say <Each java="n -> n" rust="|n| n" swift="{ $0 }" csharp="n => n" fsharp="id" />.'), []);
});
