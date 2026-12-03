// The coloured blocks' tests: node --test docs/src/lib/coloured-output.test.mjs
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { colourBlocks, stripped } from './coloured-output.mjs';

const PLAIN = 'sortKeepsSize failed after 1 try (seed 0x5eed)';
const PAINTED = '\u001b[1msortKeepsSize\u001b[0m \u001b[1;31mfailed\u001b[0m after 1 try (seed 0x5eed)';

/** A directory holding `files`, name to text. */
function captures(files) {
  const dir = mkdtempSync(join(tmpdir(), 'colour-'));
  for (const [name, text] of Object.entries(files)) {
    writeFileSync(join(dir, name), text);
  }
  return dir;
}

/** A page's tree: a marker for `property`, then a block of `text`. */
function page(property, text, kind = 'output') {
  return {
    type: 'root',
    children: [
      { type: 'mdxFlowExpression', value: `/* ${kind}: ${property} */` },
      { type: 'code', lang: 'text', meta: 'title="x"', value: text },
    ],
  };
}

test('stripping colour gives back the plain text', () => {
  assert.equal(stripped(PAINTED), PLAIN);
});

test('a marked block shows its coloured capture', () => {
  const dir = captures({ 'sort.SortTest.sortKeepsSize.0x5eed.ansi': PAINTED + '\n' });
  const tree = page('sort.SortTest#sortKeepsSize', PLAIN);
  colourBlocks(tree, dir);
  assert.deepEqual(tree.children[1], {
    type: 'code',
    lang: 'ansi',
    meta: 'title="x"',
    value: PAINTED,
  });
});

test('a pass is coloured as a failure is', () => {
  const dir = captures({ 'sort.SortTest.sortKeepsSize.0x5eed.ansi': PAINTED });
  const tree = page('sort.SortTest#sortKeepsSize', PLAIN, 'passes');
  colourBlocks(tree, dir);
  assert.equal(tree.children[1].lang, 'ansi');
});

test('of several captures of one property, the one whose text is the block is shown', () => {
  const other = PAINTED.replaceAll('0x5eed', '0x5');
  const dir = captures({
    'sort.SortTest.sortKeepsSize.0x5.ansi': other,
    'sort.SortTest.sortKeepsSize.0x5eed.ansi': PAINTED,
  });
  const tree = page('sort.SortTest#sortKeepsSize', PLAIN);
  colourBlocks(tree, dir);
  assert.equal(tree.children[1].value, PAINTED);
});

test('a property with no capture stays plain', () => {
  const tree = page('sort.SortTest#sortKeepsSize', PLAIN);
  colourBlocks(tree, captures({}));
  assert.equal(tree.children[1].lang, 'text');
  assert.equal(tree.children[1].value, PLAIN);
});

test('a capture that is not the block fails the build', () => {
  const dir = captures({ 'sort.SortTest.sortKeepsSize.0x5eed.ansi': PAINTED });
  const tree = page('sort.SortTest#sortKeepsSize', PLAIN + ' and more');
  assert.throws(() => colourBlocks(tree, dir), /just docs-output/);
});

test('another kind of block, or one a marker is not right above, stays as it is', () => {
  const dir = captures({ 'sort.SortTest.sortKeepsSize.0x5eed.ansi': PAINTED });
  const capture = page('sort.SortTest#sortKeepsSize', PLAIN, 'throws');
  colourBlocks(capture, dir);
  assert.equal(capture.children[1].lang, 'text');
  const apart = page('sort.SortTest#sortKeepsSize', PLAIN);
  apart.children.splice(1, 0, { type: 'paragraph', children: [] });
  colourBlocks(apart, dir);
  assert.equal(apart.children[2].lang, 'text');
});

test('a block inside a component is found', () => {
  const dir = captures({ 'sort.SortTest.sortKeepsSize.0x5eed.ansi': PAINTED });
  const tree = {
    type: 'root',
    children: [{ type: 'mdxJsxFlowElement', children: page('sort.SortTest#sortKeepsSize', PLAIN).children }],
  };
  colourBlocks(tree, dir);
  assert.equal(tree.children[0].children[1].lang, 'ansi');
});
