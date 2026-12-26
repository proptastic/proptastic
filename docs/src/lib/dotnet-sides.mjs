// F# is written by the C# edition: the same contract, repository and release, `of: 'csharp'` in
// src/editions.mjs, with a tab and a switch side of its own. A part whose C# side says the same to
// an F# reader, a command or a sentence with no code in it, needs no side for F#: its tab shows
// C#'s. One with C# in it needs its own, and until that's written the tab shows the C# and says so
// (EditionTabs.astro), and scripts/check-editions.mjs lists it: a release has none left.

const escaped = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** What F# writes as C# does: the types a pin of steps is made of, and NodaTime's zones. */
const ALIKE = /(?<!\.)\b(?:Step|Handle)\(|\bRegions\.Zones\(/g;

/** Whether `text` has the contract's words as C# spells them in code: `` `ForAll( ``, `.Check(`. */
function spelled(text, words) {
  const forms = words.map((word) => escaped(word.charAt(0).toUpperCase() + word.slice(1)));
  return new RegExp(`(?:[.\`>]|\\b)(?:${forms.join('|')})\\(`).test(text.replace(ALIKE, ''));
}

/** What a page's source shows as C#: a snippet, a capture that isn't F#'s, or a part coming to C#. */
const SHOWN = /<CSharpSnippet\b|<CSharpOutput\s+name="(?!fsharp)|<Coming\s[^>]*edition="csharp"/;

/** Whether `source`, a side as a page writes it, has C# in it that an F# reader wouldn't write. */
export function needsFSharp(source, words = []) {
  if (SHOWN.test(source)) return true;
  return words.length > 0 && spelled(source.replace(/<!--.*?-->|\{\/\*.*?\*\/\}/gs, ''), words);
}

/** The mark CSharpOutput leaves in the page, so a built side can be told apart too. */
export const CAPTURED = '<!-- csharp -->';

/** Whether `html`, a side as it's built, has C# in it: `needsFSharp`, for the component. */
export function showsCSharp(html, words) {
  return html.includes('data-language="csharp"') || html.includes('data-coming="csharp"') || html.includes(CAPTURED) || spelled(html, words);
}
