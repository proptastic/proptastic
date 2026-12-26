// The cheatsheet's PDFs, by edition and paper, under the built site: the home edition's keep the
// names they always had, and each other edition's carry its id. An edition gets a sheet only once
// the page has something of its own: while every one of its sides is still a <Coming> marker, its
// sheet would be a page of nothing but markers, so there's no PDF and no button for it.
// F#'s waits until no side of it shows C# (dotnet-sides.mjs), as the sheet would be half another's.
import { HOME } from '../editions.mjs';
import { needsFSharp } from './dotnet-sides.mjs';

/** The files `edition`'s sheet prints into, by Chromium's paper format. */
export function pdfs(edition) {
  const named = edition === HOME ? '' : `-${edition}`;
  return {
    A4: `cheatsheet/proptastic-cheatsheet${named}-a4.pdf`,
    Letter: `cheatsheet/proptastic-cheatsheet${named}-letter.pdf`,
  };
}

/** A side's line that says it's coming, or says nothing. */
const AWAITING = /^\s*(?:<Coming\s[^>]*\/>\s*)?$/;

/**
 * The editions of `editions` whose sheet `text`, the cheatsheet page, prints: `home` always, and
 * each other edition with at least one side, `<div slot="…">`, holding more than a <Coming> marker.
 * The caller passes src/editions.mjs's EDITIONS and HOME, so this file imports no more of it than
 * it did: the build's chunks keep the shape they had.
 */
export function sheetEditions(text, editions, home = HOME) {
  const real = new Set([home]);
  let side;
  for (const line of text.split('\n')) {
    const opened = line.match(/^<div slot="(?<id>[^"]+)">/);
    if (opened) {
      side = opened.groups.id;
    } else if (/^<\/div>/.test(line)) {
      side = undefined;
    } else if (side !== undefined && !AWAITING.test(line)) {
      real.add(side);
    }
  }
  const sides = text.split(/^<EditionTabs>$/m).slice(1).map((group) => (id) => group.match(new RegExp(`^<div slot="${id}">\\n(.*?)^</div>`, 'ms'))?.[1]);
  const borrows = (id, of) => sides.some((side) => needsFSharp(side(id) ?? side(of) ?? ''));
  return editions.filter(({ id, of }) => real.has(id) && !(of && borrows(id, of))).map(({ id }) => id);
}
