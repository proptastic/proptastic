// The maintainers' references, taken out of text a reader sees. The contract, the schemas and the
// library's doc comments cite the decisions and the cards behind a rule, `(decision 81)` or
// `(E26)`, for whoever changes it; a reader of the site has no use for them. The generated pages
// show that text through `plain`, and scripts/check-references.mjs fails the build on any left.

/** A decision cited: `decision 81`, `decisions 79 and 80`, `decisions 150, 171 and 172`. */
const DECISION = String.raw`\b[Dd]ecisions?\s+(?:D?\d+)(?:(?:,\s+|\s+and\s+|\s+to\s+)(?:D?\d+))*(?:\s+of\s+the\s+Rust\s+plan)?`;

/** A rule's, a difference's or a card's id, or a pull request: `E26`, `N21`, `EC20`, `PD7`, `proptastic-rs#38`. */
const ID = String.raw`(?<![-+\w])(?:EC|RS|RL|RD|RH|LD|PD|E|J|R|S|N|B|P|D)\d{1,3}[a-z]?\b|\bproptastic(?:-rs|-swift|-dotnet)?#\d+`;

/** A note of where a rule came from, with no use to a reader. */
const SOURCE = String.raw`the contract's Rust review|the edge survey|the [A-Z]{1,3}\d+ spike|decided for \d+\.\d+\.\d+ by Brian|built in proptastic(?:-rs)?#\d+|amends ${DECISION}|amending ${DECISION}`;

/** A date, which goes with the references it stands beside: `6 Dec 2026`. */
const DATE = /^\d{1,2} (?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) \d{4}$/;

/** One of a parenthesis's references, a pull request's bare number, `#109`, among them. */
const REFERENCE = new RegExp(`^(?:${SOURCE}|${DECISION}|${ID}|#\\d+)$`);

/** Every reference a text holds, as check-references.mjs looks for them. */
export const ANY_REFERENCE = new RegExp(`${DECISION}|${ID}`, 'g');

/**
 * Sentences that lean on a reference, said without it. Each is the contract's or a doc comment's
 * own words, so one that changes there shows up in check-references.mjs, to be said here again.
 */
const SAID = [
  // The schemas'.
  [', and from an edition before decision 107.', ', and from an edition before 1.0.0.'],
  [' Absent from a CLI before decision 76.', ' Absent from a CLI before 1.0.0.'],
  [', and from a CLI before decision 107.', ', and from a CLI before 1.0.0.'],
  ['a manifest written before decision 75 has none', 'a manifest written before 1.0.0 has none'],
  // The contract's differences, on the vocabulary and Language types.
  ['as R1 does for draws', 'as `for_all((a, b))` does for draws'],
  ["R1's: Rust has no", 'Rust has no'],
  ["Rust's answer to J5:", "Rust's answer to Java's `Points`:"],
  ["Rust's answer to J6:", "Rust's answer to Java's `Probes`:"],
  ["Rust's answer to J7:", "Rust's answer to Java's `Fuzzing`:"],
  ["Rust's answer to R13 for tasks.", "Rust's answer to `proptastic::sync`, for tasks."],
  ["as R4's `domain_of` does", 'as `domain_of` does'],
  ["as R11's `.show()` does", 'as `.show()` does'],
  ["as R28's `domains_under` does", 'as `domains_under` does'],
  ['Decision 114 frees a drawn value', 'proptastic frees a drawn value'],
  ["where decision 66's is a hash of its place", "where the Java agent's is a hash of its place"],
  ["where decision 66's saturates at 255", "where the Java agent's saturates at 255"],
  [
    'and the RS2 spike found which ones a stable build needs: with one undefined, the link fails. The safe interface\'s names settle with RL19.',
    "and a stable build needs these: with one undefined, the link fails. The safe interface's names aren't settled yet.",
  ],
  ["Decision 69 runs a property's corpus entries before it searches", "A search runs a property's corpus entries first"],
  ["decision 71's string comparisons:", "the string comparisons a Java search notes:"],
  ["where decision 71's keeps both sides", "where Java's keeps both sides"],
  ['is what decision 71 counts on', 'is what the dictionary counts on'],
  ["that std's hasn't, which R13 rules out,", "that std's hasn't, and `proptastic::sync` keeps std's names,"],
  ['Decision 82 already refuses what a type can\'t hold', '`decimals()` already refuses what a type can\'t hold'],
  ['It draws as decision 87 says, the near end', 'It draws the near end'],
  ["within decision 39's bounds", 'within the bounds threads are played in'],
  ['Decision 39 can only name a stuck thread and leave it running', 'A stuck thread can only be named and left running'],
  ['set as R13 says', 'set as `proptastic::sync` needs'],
  ["a shown value is Java's since proptastic-rs#174.", "a shown value is written as Java's is."],
  ["where Java takes decision 81's whole window", 'where Java takes the whole window its dates draw from'],
  ['which decision 165 leaves out', "which a search's count of branches leaves out"],
  ["EC9's invalid UTF-8 from `bytes()`", 'The invalid UTF-8 `bytes()` draws among its edges'],
];

/** `text` with no parenthesis of references, and each of a list of references and words cut. */
export function plain(text) {
  if (!text) return text;
  let out = text;
  out = out.replace(/\s*\(([^()]*)\)/g, (whole, inside) => {
    const marked = inside.replace(new RegExp(SOURCE, 'g'), '\u0000').replace(new RegExp(DECISION, 'g'), '\u0000');
    // Parts and the separators between them, `, `, `; ` or ` and `: a reference goes with the
    // separator before it, or the one after it when it comes first.
    const pieces = marked.split(/(,\s*|;\s*|\s+and\s+)/);
    const cited = (part) => part.trim() === '\u0000' || REFERENCE.test(part.trim());
    const dated = pieces.some((piece, i) => i % 2 === 0 && cited(piece));
    const isReference = (part) => cited(part) || (dated && DATE.test(part.trim()));
    const kept = [];
    for (let i = 0; i < pieces.length; i += 2) {
      if (isReference(pieces[i])) continue;
      if (kept.length > 0) kept.push(pieces[i - 1]);
      kept.push(pieces[i]);
    }
    if (kept.length === pieces.length) return whole;
    if (kept.length === 0) return '';
    return `${/^\s/.test(whole) ? ' ' : ''}(${kept.join('')})`;
  });
  for (const [from, to] of SAID) out = out.replaceAll(from, to);
  return out;
}
