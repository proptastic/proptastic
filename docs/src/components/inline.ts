// The generated pages' text is Markdown with only inline code in it, as the library's tables
// write it: `0x5eed`. This turns it into HTML, escaping everything else, with the maintainers'
// references, `(decision 81)`, taken out.
import { plain } from '../lib/references.mjs';

const escape = (text: string) =>
  text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');

export function inline(markdown: string): string {
  return plain(markdown)
    .split('`')
    .map((part, index) => (index % 2 === 1 ? `<code>${escape(part)}</code>` : escape(part)))
    .join('');
}
