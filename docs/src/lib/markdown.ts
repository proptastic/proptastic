// A doc comment as HTML, for the API reference. The comments are Markdown already, their
// references to other types written as links between the reference's pages by the doclet. The
// maintainers' references, `(decision 81)`, are taken out.
import { createMarkdownProcessor } from '@astrojs/markdown-remark';
import { plain } from './references.mjs';

const processor = await createMarkdownProcessor();

/** `text` as HTML; `inline` for a sentence in a table cell, without a paragraph around it. */
export async function markdown(text: string, inline = false): Promise<string> {
  const html = (await processor.render(plain(text))).code;
  return inline ? html.replace(/^<p>([\s\S]*)<\/p>\s*$/, '$1') : html;
}
