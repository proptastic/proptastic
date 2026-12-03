// A failure or a pass a page shows, in the colours a terminal shows it in. A page writes what a
// property printed as plain text, marked `{/* output: class#method */}` or `{/* passes: … */}`, and
// DocsTest holds that text to a real run. It also runs the property with PROPTASTIC_COLOR=always and
// keeps what it printed, escape codes and all, in src/data/colour/<class>.<method>.<seed>.ansi
// (`example` for a pinned example's failure, which has no seed). This plugin shows that capture in
// the block's place, as Expressive Code's `ansi` language, so the page's source stays plain text a
// person can read and diff, and the colour is never written by hand.
//
// It shows the capture whose text, colour stripped, is the block's, so a capture left behind by an
// older run is never shown. A property that prints no colour has no capture, and its block stays
// plain. A capture of the property that no longer matches the block fails the build: `just
// docs-output` writes both again.
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

/** A block's marker, an MDX comment: the kind and the property it's of. */
const MARKER = /^\/\* (?<kind>output|passes): (?<property>[^\s*]+) \*\/$/;

/** An SGR escape, which is all the colour proptastic prints. */
const ESCAPE = /\u001b\[[0-9;]*m/g;

/** `text` with its colour taken out: what a reader without colour sees. */
export function stripped(text) {
  return text.replace(ESCAPE, '');
}

/**
 * The coloured capture of `property`, `class#method`, whose text is `plain`, from the captures in
 * `dir`: undefined when the property has none, as when it prints no colour.
 */
export function coloured(dir, property, plain) {
  const prefix = property.replace('#', '.') + '.';
  const names = existsSync(dir)
    ? readdirSync(dir).filter((name) => name.startsWith(prefix) && name.endsWith('.ansi'))
    : [];
  if (names.length === 0) {
    return undefined;
  }
  const wanted = plain.trimEnd();
  for (const name of names) {
    const text = readFileSync(join(dir, name), 'utf8').trimEnd();
    if (stripped(text) === wanted) {
      return text;
    }
  }
  throw new Error(
    `no coloured capture of ${property} in ${dir} is the page's block: just docs-output`,
  );
}

/** Each marked block in `tree` given its coloured capture from `dir`, where it has one. */
export function colourBlocks(tree, dir) {
  const visit = (node) => {
    const children = node.children ?? [];
    for (let i = 0; i + 1 < children.length; i++) {
      const marker = children[i];
      const block = children[i + 1];
      if (marker.type !== 'mdxFlowExpression' || block.type !== 'code') {
        continue;
      }
      const found = MARKER.exec(marker.value.trim());
      if (found === null) {
        continue;
      }
      const text = coloured(dir, found.groups.property, block.value);
      if (text !== undefined) {
        block.lang = 'ansi';
        block.value = text;
      }
    }
    children.forEach(visit);
  };
  visit(tree);
}

/** The remark plugin: the captures are read from src/data/colour, under the site's root. */
export default function colouredOutput() {
  const dir = join(process.cwd(), 'src', 'data', 'colour');
  return (tree) => colourBlocks(tree, dir);
}
