// How each edition writes a contract word, for the pages' shared prose: `.check(…)` is C#'s
// `.Check(…)` and F#'s `check …`. <Word> writes one, <Vocabulary> a table of them, and
// `editionWords`, a remark plugin, each one a page's shared prose has as plain code. So a sentence
// is written once, in Java's form, and every reader sees their own language's.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { contractId, EDITIONS } from '../editions.mjs';

/**
 * The names an edition has for a contract word besides, or `instead` of, the word in its casing:
 * each a word a `language` difference of that edition lists in its `items`. A difference names
 * them but not the word they stand for, so this table places them, for the Vocabulary page and
 * <Word>; Vocabulary.astro holds it to the contract both ways.
 */
export const OWN = {
  rust: {
    checkEquals: { names: ['checkEq'], instead: true },
    checkOrdering: { names: ['checkOrd', 'checkOrdBy'], instead: true },
    domains: { names: ['domainsUnder'], instead: false },
    emails: { names: ['emailsAt'], instead: false },
    urls: { names: ['urlsAt'], instead: false },
    paths: { names: ['pathsUnder'], instead: false },
  },
  fsharp: {
    with: { names: ['withMember'], instead: true },
    when: { names: ['onlyWhen'], instead: true },
    id: { names: ['withId'], instead: true },
  },
};

/** The words F# has in a module rather than on their own: a domain's, and a run of steps'. */
const MODULES = {
  Domain:
    'from edges writtenAs matching finite with map filter flatMap atLeast atMost greaterThan lessThan ofSize ofLength averageSize averageLength nonEmpty nonBlank singleLine loneSurrogates excluding on every inZones places inSerials mistyped inBase64 inHex nonCanonical named',
  Steps: 'step when invariant record lock thread first handles fromState',
};
const MODULE = new Map(Object.entries(MODULES).flatMap(([module, words]) => words.split(' ').map((word) => [word, module])));

/** What F# calls on a value, as C# does, `accounts.Keep account`, not a function of proptastic's. */
const MEMBERS = new Set(['keep', 'drop']);

/** Drawing by type, which each language says its own way: `any(…)`. */
const BY_TYPE = { rust: 'any::<…>()', csharp: 'Any<…>()', fsharp: 'any<…> ()' };

/** `word` in an edition's casing: `forAll`, Rust's `for_all`, C#'s `ForAll`. F#'s are camelCase. */
export function cased(contract, word, edition) {
  switch (contract.casing[edition]) {
    case 'snake_case':
      return word.replace(/(?<lower>[a-z0-9])(?<upper>[A-Z])/g, '$<lower>_$<upper>').toLowerCase();
    case 'PascalCase':
      return word.charAt(0).toUpperCase() + word.slice(1);
    default:
      return word;
  }
}

/** A call's arguments as F# writes them after the word: ` …`, ` ()`, ` 10_000`, ` (zones ())`. */
function applied(after, { chained, inner }) {
  if (after === '') return '';
  const args = after.slice(1, -1);
  if (args === '') return chained ? '' : ' ()';
  if (/\($|\)$/.test(args)) return ` (${inner(args)})`;
  return ` ${args.replace(/, /g, ' ')}`;
}

/** A word on its own, called, or in a chain: `forAll`, `integers()`, `.ofSize(…)`, `lists(integers())`. */
const CODE = /^(?<before>\.?)(?<word>[a-z][A-Za-z]*)(?<after>\((?:…|[A-Za-z]\w*(?:, …)?|"[^"]*"|\d[\d_]*|[a-z][A-Za-z]*\(\))?\))?$/;

/**
 * `name`, with what's `before` and `after` it, as `edition` writes it, given the edition's
 * spelling of the bare word: F#'s takes its arguments after a space, from its module.
 */
export function written(contract, { name, spelling, before = '', after = '' }, edition) {
  const inner = (code) => {
    const found = CODE.exec(code)?.groups;
    if (found === undefined) return code;
    return written(contract, { name: found.word, spelling: cased(contract, found.word, edition), before: found.before, after: found.after ?? '' }, edition);
  };
  if (name === 'any' && before === '' && after === '(…)' && BY_TYPE[edition]) return BY_TYPE[edition];
  // A handle is a case of F#'s, which takes its arguments in brackets.
  if (edition === 'fsharp' && name === 'handle' && after !== '') return `Handle${after}`;
  if (edition === 'fsharp' && MEMBERS.has(name)) return `${before}${cased(contract, name, 'csharp')}${applied(after, { chained: false, inner })}`;
  if (edition === 'fsharp') {
    const chained = before === '.' && name !== 'check';
    const module = MODULE.has(name) ? `${MODULE.get(name)}.` : '';
    return `${module}${spelling}${applied(after, { chained, inner })}`;
  }
  const args = /^\([a-z][A-Za-z]*\(\)\)$/.test(after) ? `(${inner(after.slice(1, -1))})` : after;
  return `${before}${spelling}${args}`;
}

/** Whether a difference still holds: see `holds` in contract.ts, which this mirrors for a word. */
function absent(contract, word, edition) {
  const id = contractId(edition);
  return contract.differences.some(
    ({ kind, retired, editions = [], items = [] }) =>
      !retired && kind === 'absent' && editions.includes(id) && items.includes(`word:${word}`),
  );
}

/** Each spelling of `code` with the editions that write it so, in their order: `.check(…)` and `.Check(…)`. */
export function spellings(forms) {
  const byForm = new Map();
  for (const { id, form } of forms) byForm.set(form, [...(byForm.get(form) ?? []), id]);
  return [...byForm].map(([form, ids]) => ({ form, ids }));
}

/** The attributes of a part shown to readers of `ids`: C#'s is F#'s too, unless F# isn't among them. */
export function shownTo(ids) {
  const except = EDITIONS.filter(({ id, of }) => of !== undefined && ids.includes(of) && !ids.includes(id)).map(({ id }) => id).join(' ');
  return { 'data-edition-only': ids.join(' '), ...(except && { 'data-edition-except': except }) };
}

/**
 * Words that also name something else where a page writes them bare, `check` a method of the
 * page's own or `corpus` a command: written each edition's way only when called or in a chain.
 */
const PLAIN = new Set(
  'check example examples via id seed domain draw any from finite when step steps command spec lean target record lock thread first keep drop handle handles threads on every dates times offsets zones domains paths bytes floats places numerals named sets maps lists strings booleans doubles integers edges allow with map filter'.split(' '),
);

/** What `code`, in shared prose, is to each edition; none if it's no word of the contract's. */
export function formsOf(code, contract) {
  const found = CODE.exec(code)?.groups;
  if (found === undefined) return undefined;
  const { before, word, after = '' } = found;
  if (!contract.words.some(({ word: known }) => known === word)) return undefined;
  if (before === '' && after === '' && PLAIN.has(word)) return undefined;
  // `check("A")` with nothing before it is a method of the page's own: a property's follows a dot.
  if (before === '' && word === 'check') return undefined;
  return EDITIONS.map(({ id }) => {
    if (absent(contract, word, id)) throw new Error(`\`${code}\`: ${id} has no such word, so say it in the tabs`);
    const own = OWN[id]?.[word];
    const spelling = cased(contract, own?.instead ? own.names[0] : word, id);
    return { id, form: written(contract, { name: word, spelling, before, after }, id) };
  });
}

/** The parts of a page that aren't shared prose: the tabs, one edition's, and what's named apart. */
const APART = new Set(['EditionTabs', 'EditionOnly', 'Coming', 'heading']);

/** Each shared code span of `tree` that's a contract word, as a span for each spelling of it. */
export function spellWords(tree, contract, where = 'a page') {
  const visit = (node) => {
    if (!node.children || APART.has(node.name) || APART.has(node.type)) return;
    node.children = node.children.flatMap((child) => {
      if (child.type !== 'inlineCode') {
        visit(child);
        return [child];
      }
      let forms;
      try {
        forms = formsOf(child.value, contract);
      } catch (error) {
        throw new Error(`${where}, line ${child.position?.start.line}: ${error.message}`);
      }
      const each = forms && spellings(forms);
      return each === undefined || each.length === 1 ? [child] : parts(each);
    });
  };
  visit(tree);
}

const element = (attributes, children) => ({
  type: 'mdxJsxTextElement',
  name: 'span',
  attributes: Object.entries(attributes).map(([name, value]) => ({ type: 'mdxJsxAttribute', name, value })),
  children,
});

/** A span for each spelling, a slash between them for what reads the page without its styles. */
const parts = (each) =>
  each.flatMap(({ form, ids }, index) => [
    ...(index > 0 ? [element({ class: 'edition-between' }, [{ type: 'text', value: ' / ' }])] : []),
    element({ class: 'edition-only word', ...shownTo(ids) }, [{ type: 'inlineCode', value: form }]),
  ]);

/** Whether a page is every edition's: not one marked as some editions' own, nor one comparing them. */
const COMPARES = /\/(?:editions|reference\/vocabulary|guides\/language-types)\.mdx$/;

/** The remark plugin. */
export default function editionWords() {
  const contract = JSON.parse(readFileSync(join(process.cwd(), '..', 'contract', 'v1.json'), 'utf8'));
  return (tree, file) => {
    const path = file.path ?? file.history?.[0] ?? '';
    const marked = file.data?.astro?.frontmatter?.editions;
    if (!path.endsWith('.mdx') || COMPARES.test(path) || marked !== undefined) return;
    spellWords(tree, contract, path);
  };
}
