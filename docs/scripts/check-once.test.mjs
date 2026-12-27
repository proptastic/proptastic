import assert from 'node:assert/strict';
import { test } from 'node:test';
import { besides } from '../src/editions.mjs';
import { twice } from './check-once.mjs';

const part = (edition, text, except) =>
  `<div class="edition-only" data-edition-only="${edition}"${except ? ` data-edition-except="${except}"` : ''}><div>${text}</div></div>`;

test("C#'s part beside F#'s own shows twice in F#, whichever comes first", () => {
  assert.deepEqual(twice(`${part('csharp', 'one')} ${part('fsharp', 'two')}`), [{ language: 'fsharp', text: 'one' }]);
  const unseen = '<script>choose();</script><style>a { b: c }</style>';
  assert.deepEqual(twice(part('csharp', 'one') + unseen + part('fsharp', 'two')), [{ language: 'fsharp', text: 'one' }]);
  assert.deepEqual(twice(part('fsharp', 'two') + part('csharp', 'one')), [{ language: 'fsharp', text: 'one' }]);
});

test("a part that's except F#'s, alone, or apart from F#'s shows once", () => {
  assert.deepEqual(twice(part('csharp', 'one', 'fsharp') + part('fsharp', 'two')), []);
  assert.deepEqual(twice(part('rust', 'one') + part('csharp', 'two')), []);
  assert.deepEqual(twice(`${part('csharp', 'one')}<p>Between.</p>${part('fsharp', 'two')}`), []);
});

test('a part is except the languages it writes that have a part of their own', () => {
  assert.equal(besides('csharp', ['java', 'csharp', 'fsharp']), 'fsharp');
  assert.equal(besides('csharp', ['java', 'csharp']), undefined);
  assert.equal(besides('java', ['java', 'fsharp']), undefined);
});
