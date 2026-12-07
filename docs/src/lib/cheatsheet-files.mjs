// The cheatsheet's PDFs, by edition and paper, under the built site: the home edition's keep the
// names they always had, and each other edition's carry its id.
import { HOME } from '../editions.mjs';

/** The files `edition`'s sheet prints into, by Chromium's paper format. */
export function pdfs(edition) {
  const named = edition === HOME ? '' : `-${edition}`;
  return {
    A4: `cheatsheet/proptastic-cheatsheet${named}-a4.pdf`,
    Letter: `cheatsheet/proptastic-cheatsheet${named}-letter.pdf`,
  };
}
