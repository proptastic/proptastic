// No reader sees one thing twice. C#'s parts are F#'s too, unless a part says `except="fsharp"`, so
// where each language has a part of its own, side by side, C#'s must say so, or F# shows both: the
// cheatsheet once had two rows of download buttons. `besides`, in src/editions.mjs, says it for a
// component that makes a part for each edition.
//
// It reads the built site and fails naming each page with C#'s part right beside F#'s.
//
//   node scripts/check-once.mjs [dist]
import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { EDITIONS } from '../src/editions.mjs';

const PART = /<(?<tag>\w+)\b[^>]*\bdata-edition-only="(?<edition>[^"]+)"[^>]*>/g;

/** What an <EditionOnly> leaves after its part, which nobody sees. */
const UNSEEN = /<(script|style)\b[\s\S]*?<\/\1>/g;

/** Where the element opened by the tag at `from`, `tag` by name, ends in `html`. */
function end(html, from, tag) {
  const tags = new RegExp(`<(?<close>/?)${tag}\\b[^>]*>`, 'g');
  tags.lastIndex = from;
  let depth = 0;
  for (let found = tags.exec(html); found; found = tags.exec(html)) {
    depth += found.groups.close ? -1 : 1;
    if (depth === 0) return tags.lastIndex;
  }
  return html.length;
}

/** The text of each part in `html` a language shows beside its own part, with that language's id. */
export function twice(html, editions = EDITIONS) {
  const parts = [...html.matchAll(PART)].map((found) => ({
    edition: found.groups.edition,
    except: (/\bdata-edition-except="([^"]*)"/.exec(found[0])?.[1] ?? '').split(' '),
    from: found.index,
    to: end(html, found.index, found.groups.tag),
  }));
  return parts.slice(1).flatMap((part, before) => {
    const beside = parts[before];
    if (part.from < beside.to || html.slice(beside.to, part.from).replace(UNSEEN, '').trim() !== '') return [];
    return [[beside, part], [part, beside]]
      .filter(([whole, own]) => {
        const language = editions.find(({ id }) => id === own.edition);
        return language?.of === whole.edition && !whole.except.includes(own.edition);
      })
      .map(([whole, own]) => ({
        language: own.edition,
        text: html.slice(whole.from, whole.to).replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim(),
      }));
  });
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
  const found = pages(dist).sort().flatMap((path) =>
    twice(readFileSync(path, 'utf8')).map(({ language, text }) => `${relative(dist, path)}: ${language} shows this and its own: ${text.slice(0, 80)}`),
  );
  for (const line of found) console.error(line);
  if (found.length > 0) {
    console.error('check-once: give the part `except`, with `besides` in src/editions.mjs');
    process.exit(1);
  }
  console.log('check-once: no page shows a reader one part twice');
}
