import assert from 'node:assert/strict';
import { test } from 'node:test';
import { sheetEditions } from './cheatsheet-files.mjs';

const THREE = [
  { id: 'java', label: 'Java' },
  { id: 'rust', label: 'Rust' },
  { id: 'swift', label: 'Swift' },
];

const group = (swift) =>
  `<EditionTabs>\n<div slot="java">\n\n\`\`\`java\nforAll(ints)\n\`\`\`\n\n</div>\n<div slot="rust">\n\n<RustSnippet name="a" />\n\n</div>\n<div slot="swift">\n\n${swift}\n\n</div>\n</EditionTabs>\n`;

const coming = '<Coming edition="swift" slice="SD3" />';

test('an edition whose every side is coming gets no sheet', () => {
  const page = group(coming) + group(coming);
  assert.deepEqual(sheetEditions(page, THREE, 'java'), ['java', 'rust']);
});

test('one real side gives an edition its sheet', () => {
  const page = group(coming) + group('<SwiftSnippet name="cheatsheet-check" />');
  assert.deepEqual(sheetEditions(page, THREE, 'java'), ['java', 'rust', 'swift']);
});

test('words on a side are real', () => {
  assert.deepEqual(sheetEditions(group('Draws any `Int`.'), THREE, 'java'), ['java', 'rust', 'swift']);
});

test('the home edition always has its sheet', () => {
  assert.deepEqual(sheetEditions('', THREE, 'java'), ['java']);
});
