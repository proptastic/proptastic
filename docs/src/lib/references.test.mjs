import assert from 'node:assert/strict';
import { test } from 'node:test';
import { plain } from './references.mjs';
import { references, visibleText } from '../../scripts/check-references.mjs';

test('a parenthesis of references goes, with the space before it', () => {
  assert.equal(plain('shrinks toward zero (decision 81).'), 'shrinks toward zero.');
  assert.equal(plain('pinned (decisions 150, 171 and 172).'), 'pinned.');
  assert.equal(plain('a locale (decision 162, EC20) and'), 'a locale and');
  assert.equal(plain('drawn by type (E26).'), 'drawn by type.');
});

test('a difference of the .NET edition, a card and a bare pull request go too', () => {
  assert.equal(plain('as `checkAsync` says (N22), and'), 'as `checkAsync` says, and');
  assert.equal(plain('on the other targets only (PD7, proptastic-rs#147).'), 'on the other targets only.');
  assert.equal(plain('the form (decision 127; proptastic-rs#91 and #109).'), 'the form.');
  assert.equal(plain('a lost update (200 of 200 runs; the AS0 spike, proptastic-rs#122), which'), 'a lost update (200 of 200 runs), which');
});

test('a reference beside words a reader needs goes alone', () => {
  assert.equal(plain('The paths module (decision 120, provisional): path text'), 'The paths module (provisional): path text');
  assert.equal(plain('(6 Dec 2026, EC17, the edge survey; 1.1.0, both editions)'), '(1.1.0, both editions)');
});

test('a parenthesis with no reference stays as it is', () => {
  assert.equal(plain('the paper (A4 or US Letter)'), 'the paper (A4 or US Letter)');
  assert.equal(plain('U+D800 to U+DFFF (the surrogates)'), 'U+D800 to U+DFFF (the surrogates)');
  assert.equal(plain('released (5 Dec 2026).'), 'released (5 Dec 2026).');
});

test('a sentence that leans on a reference says the thing itself', () => {
  assert.equal(
    plain('absent when every label was told, and from an edition before decision 107.'),
    'absent when every label was told, and from an edition before 1.0.0.',
  );
});

test('the check finds what a reader would see, not code blocks or markup', () => {
  const html = '<p>Shrinks toward zero (decision 81), as <code>E26</code> says.</p><pre>R39 in an output</pre>';
  const text = visibleText(html);
  assert.deepEqual(
    references(text).map((found) => found.split(':')[0]),
    ['decision 81', 'E26'],
  );
  assert.deepEqual(references(visibleText('<p>U+D800, A4, SHA-256, HKUST-CS98-01 and 1.1.0</p>')), []);
});

test('bytes in hex are not ids, and an id beside them still is', () => {
  assert.deepEqual(references(visibleText('<p>It kept <code>4F 01 FF 7B B7 80 …</code> first.</p>')), []);
  const found = references('4F 01 B7 (decision 81), and P2 or B7 80 alone');
  assert.deepEqual(
    found.map((each) => each.split(':')[0]),
    ['decision 81', 'P2', 'B7'],
  );
  assert.match(found[0], /4F 01 B7 \(decision 81\)/);
});
