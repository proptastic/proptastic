import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { formsOf, shownTo, spellings, spellWords } from './words.mjs';

const contract = JSON.parse(readFileSync(new URL('../../../contract/v1.json', import.meta.url), 'utf8'));
const each = (code) => formsOf(code, contract)?.map(({ form }) => form);

test('a word in a chain is each edition’s own, F#’s from its module', () => {
  assert.deepEqual(each('.check(…)'), ['.check(…)', '.check(…)', '.check(…)', '.Check(…)', 'check …']);
  assert.deepEqual(each('.check()'), ['.check()', '.check()', '.check()', '.Check()', 'check ()']);
  assert.deepEqual(each('.exhaustively()').at(-1), 'exhaustively');
  assert.deepEqual(each('.ofLength(5)'), ['.ofLength(5)', '.of_length(5)', '.ofLength(5)', '.OfLength(5)', 'Domain.ofLength 5']);
  assert.deepEqual(each('.when(…)').at(-1), 'Steps.onlyWhen …');
  assert.deepEqual(each('.keep(value)').at(-1), '.Keep value');
});

test('a word called is each edition’s own', () => {
  assert.deepEqual(each('lists(integers())'), ['lists(integers())', 'lists(integers())', 'lists(integers())', 'Lists(Integers())', 'lists (integers ())']);
  assert.deepEqual(each('any(…)'), ['any(…)', 'any::<…>()', 'any(…)', 'Any<…>()', 'any<…> ()']);
  assert.deepEqual(each('lock("account")').at(-1), 'Steps.lock "account"');
  assert.deepEqual(each('handle(…)').at(-1), 'Handle(…)');
});

test('what isn’t a word of the contract, or may be the page’s own, is left as it is', () => {
  for (const code of ['quantities()', '.git', 'check("A")', 'example', 'x == 1000', '.map(n -> n * 100)']) {
    assert.equal(each(code), undefined, code);
  }
});

test('a word an edition hasn’t got is refused', () => {
  assert.throws(() => formsOf('bigIntegers()', contract), /swift has no such word/);
});

test('editions that spell a word alike share a part, and C#’s isn’t F#’s where F# has its own', () => {
  assert.deepEqual(spellings(formsOf('.check()', contract)).map(({ ids }) => ids), [['java', 'rust', 'swift'], ['csharp'], ['fsharp']]);
  assert.deepEqual(shownTo(['csharp']), { 'data-edition-only': 'csharp', 'data-edition-except': 'fsharp' });
  assert.deepEqual(shownTo(['csharp', 'fsharp']), { 'data-edition-only': 'csharp fsharp' });
});

test('a word in a heading, or in a tab, is left alone', () => {
  const code = () => ({ type: 'inlineCode', value: '.check()' });
  const tree = {
    type: 'root',
    children: [
      { type: 'heading', children: [code()] },
      { type: 'mdxJsxFlowElement', name: 'EditionTabs', children: [{ type: 'paragraph', children: [code()] }] },
      { type: 'paragraph', children: [code()] },
    ],
  };
  spellWords(tree, contract);
  assert.equal(tree.children[0].children.length, 1);
  assert.equal(tree.children[1].children[0].children.length, 1);
  assert.equal(tree.children[2].children.filter(({ attributes }) => attributes?.some(({ value }) => value === 'edition-only word')).length, 3);
});
