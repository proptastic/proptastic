// No page shows a reader the maintainers' references: a decision's number, `(decision 81)`, or a
// rule's, a difference's or a card's id, `(E26)`. They belong in the contract, the schemas and
// the code's comments, where whoever changes a rule reads them; on a page they're noise.
//
// It reads the built site, so it sees what a reader does, the generated pages' text included,
// after src/lib/references.mjs has taken out what it can. It fails naming each page and the
// reference, with the words around it. Code blocks are left alone: an output is what it is.
//
//   node scripts/check-references.mjs [dist]
import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ANY_REFERENCE } from '../src/lib/references.mjs';

/** The text a reader sees in `html`: no scripts, styles or code blocks, no tags, entities read. */
export function visibleText(html) {
  return html
    .replace(/<(script|style|pre|svg)\b[\s\S]*?<\/\1>/g, ' ')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&#x([0-9a-f]+);/gi, (_, hex) => String.fromCodePoint(Number.parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, decimal) => String.fromCodePoint(Number(decimal)))
    .replace(/&nbsp;/g, ' ')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&amp;/g, '&')
    .replace(/\s+/g, ' ');
}

/** Bytes in hex, three or more in a row, `4F 01 B7`: a pair of them can read as a card's id. */
const BYTES = /\b(?:[0-9A-F]{2} ){2,}[0-9A-F]{2}\b/g;

/** Each reference `text` holds, with the words around it. */
export function references(text) {
  const words = text.replace(BYTES, (bytes) => ' '.repeat(bytes.length));
  return [...words.matchAll(ANY_REFERENCE)].map(
    (m) => `${m[0]}: …${text.slice(Math.max(0, m.index - 50), m.index + m[0].length + 20).trim()}…`,
  );
}

function pages(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return pages(path);
    return path.endsWith('.html') ? [path] : [];
  });
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const dist = process.argv[2] ?? fileURLToPath(new URL('../dist/', import.meta.url));
  let found = 0;
  for (const path of pages(dist).sort()) {
    for (const reference of references(visibleText(readFileSync(path, 'utf8')))) {
      console.error(`${relative(dist, path)}: ${reference}`);
      found++;
    }
  }
  if (found > 0) {
    console.error(
      `check-references: ${found} maintainers' references on the site's pages: say the thing itself, or the version`,
    );
    process.exit(1);
  }
  console.log('check-references: no page shows a decision number or a rule or card id');
}
