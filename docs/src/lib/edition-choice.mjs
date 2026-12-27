// What shows each edition's parts, <EditionOnly>, <Word> and <Each>, only while that edition is
// chosen: the choice on the page's root, and rules hiding every part that isn't for it. In every
// page's head (astro.config.mjs), so it's there before the parts are drawn. The home edition's
// show without JavaScript.
import { EDITIONS, HOME, STORED } from '../editions.mjs';

const labels = Object.fromEntries(EDITIONS.map(({ id, label }) => [label, id]));

/** The rules: a part names the editions it's for, and C#'s is F#'s too, unless it's `except` for it. */
export const css = [
  ...EDITIONS.map(({ id, of }) => {
    const root = id === HOME ? `:root:not(${EDITIONS.filter((e) => e.id !== HOME).map((e) => `[data-edition='${e.id}']`).join(', ')})` : `:root[data-edition='${id}']`;
    const mine = [id, ...(of ? [of] : [])].map((one) => `:not([data-edition-only~='${one}'])`).join('');
    return `${root} .edition-only${mine} { display: none; }`;
  }),
  ...EDITIONS.filter(({ of }) => of !== undefined).map(
    ({ id }) => `:root[data-edition='${id}'] .edition-only[data-edition-except~='${id}'] { display: none; }`,
  ),
  // The slash between two spellings is for what reads the page's text alone, such as llms.txt.
  '.edition-between { display: none; }',
].join('\n');

/** The chosen edition, as Starlight stores the synced tabs' label, on the root; a tab changes it. */
export const script = `(() => {
  const labels = ${JSON.stringify(labels)};
  const choose = () => {
    let label = null;
    try {
      label = localStorage.getItem(${JSON.stringify(STORED)});
    } catch {}
    document.documentElement.dataset.edition = labels[label] ?? ${JSON.stringify(HOME)};
  };
  choose();
  const later = (event) => {
    if (event.target?.closest?.('starlight-tabs[data-sync-key="edition"] [role="tab"]')) setTimeout(choose);
  };
  document.addEventListener('click', later);
  document.addEventListener('keyup', later);
})();`;
