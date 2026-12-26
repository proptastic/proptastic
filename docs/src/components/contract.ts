import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { contractId } from '../editions.mjs';

// The contract every edition's tests hold to, contract/v1.json, read when the site builds, so a
// page made from it says what the editions check and can't keep a word one has dropped.

/** A word of the vocabulary, as the contract lists it. */
export interface Word {
  word: string;
  on: string;
  concept: string;
  /** `planned`: decided, and in no edition yet (decision 78). */
  status?: string;
  /** The contract-held module the word is in, such as `serials`; none for a core word. */
  module?: string;
}

/** A difference between editions the contract registers, with its reason. */
export interface Difference {
  id: string;
  surface: string;
  summary: string;
  reason: string;
  editions?: string[];
  /** For an absent difference, what to use instead. */
  substitute?: string;
  kind?: string;
  /** True for what every edition does its own way. */
  each?: boolean;
  /** What the difference names: `word:zones`, `setting:PROPTASTIC_LOG`. */
  items?: string[];
  /** Why and when it stopped being one; kept so the id is never reused. */
  retired?: string;
}

/** How far an edition has come on one entry, a difference, a scenario or a docs requirement, by its id. */
export interface Adoption {
  state: string;
  /** The release a pending entry is planned for. */
  target?: string;
  /** The board's cards that will make a pending entry true. */
  cards?: string[];
}

/** An edition: its name, how far along it is, and where it lives. */
export interface Edition {
  name: string;
  status: string;
  repository?: string;
  adoption?: Record<string, Adoption>;
}

/** One row of the scalar table: a type some language has, and each edition's binding. */
export interface ScalarRow {
  scalar: string;
  concept: string;
  simplest: string;
  edges: string[];
  [edition: string]: unknown;
}

/** What every kept edition's docs owe (decision 184), each an id its adoption has an entry for. */
export interface DocsRequirement {
  id: string;
  /** What it asks, in a few words: `the README's headings and links`. */
  title: string;
  summary: string;
}

export interface Contract {
  version: string;
  editions: Record<string, Edition>;
  docs?: { rule: string; requirements: DocsRequirement[] };
  casing: Record<string, string>;
  words: Word[];
  types: { type: string; concept: string }[];
  differences: Difference[];
  scalars: { rule: string; rows: ScalarRow[] };
}

/** contract/v1.json; the site builds in docs/, one folder below it. */
export const contract: Contract = JSON.parse(
  readFileSync(join(process.cwd(), '..', 'contract', 'v1.json'), 'utf8'),
);

/** Which editions a difference is about, by name: `Each edition`, or `Rust and Swift`. */
export function whose(difference: Difference): string {
  if (difference.each) return 'Each edition';
  const names = (difference.editions ?? []).map((id) => contract.editions[id]?.name ?? id);
  return names.length > 1 ? `${names.slice(0, -1).join(', ')} and ${names.at(-1)}` : (names[0] ?? '');
}

/**
 * A word as an edition writes it: `forAll`, `for_all` where its casing is snake_case, `ForAll` where
 * it's PascalCase. F#'s are camelCase (N16), which the contract says in words, not in its casing.
 */
export function cased(word: string, edition: string): string {
  switch (contract.casing[edition]) {
    case 'snake_case':
      return word.replace(/(?<lower>[a-z0-9])(?<upper>[A-Z])/g, '$<lower>_$<upper>').toLowerCase();
    case 'PascalCase':
      return word.charAt(0).toUpperCase() + word.slice(1);
    default:
      return word;
  }
}

/**
 * Whether a difference still holds: not retired, and, for a pending one, not yet implemented by
 * every edition it names, as the contract may mark the adoption before it retires the difference.
 */
export function holds(difference: Difference): boolean {
  if (difference.retired) return false;
  if (difference.kind !== 'pending') return true;
  return (difference.editions ?? []).some(
    (edition) => contract.editions[edition]?.adoption?.[difference.id]?.state !== 'implemented',
  );
}

/** The release an edition's pending entry is planned for, if the contract names one. */
export function target(edition: string, id: string): string | undefined {
  const adoption = contract.editions[contractId(edition)]?.adoption?.[id];
  return adoption?.state === 'pending' ? adoption.target : undefined;
}

/** The release the contract plans a board card for in an edition, if a pending entry names it. */
export function cardTarget(edition: string, card: string): string | undefined {
  return Object.values(contract.editions[edition]?.adoption ?? {}).find(
    (adoption) => adoption.state === 'pending' && adoption.cards?.includes(card),
  )?.target;
}

/**
 * The names an edition has for a contract word besides, or `instead` of, the word in its casing:
 * each a word a `language` difference of that edition lists in its `items`. A difference names
 * them but not the word they stand for, so this table places them, for the Vocabulary page and
 * <Word>; Vocabulary.astro holds it to the contract both ways.
 */
export const OWN: Record<string, Record<string, { names: string[]; instead: boolean }>> = {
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

/** Whether a difference is about `edition`: every edition's, or one it lists. */
const about = (difference: Difference, edition: string) =>
  difference.each === true || (difference.editions ?? []).includes(edition);

/** The difference still held about `edition`, of one of `kinds`, whose items list `word:<item>`. */
export function listing(language: string, item: string, kinds: string[]): Difference | undefined {
  const edition = contractId(language);
  return contract.differences
    .filter(holds)
    .find(
      (difference) =>
        kinds.includes(difference.kind ?? '') &&
        about(difference, edition) &&
        (difference.items ?? []).includes(`word:${item}`),
    );
}

/** What an edition's cell shows for a word: its names, or why it has none, and the difference. */
export function cell(word: string, edition: string): { names: string[]; note?: string; id?: string } {
  const lacks = listing(edition, word, ['absent']);
  if (lacks) return { names: [], note: 'not in this edition', id: lacks.id };
  const coming = listing(edition, word, ['pending']);
  if (coming) {
    const release = target(edition, coming.id);
    return { names: [], note: release ? `coming in ${release}` : 'not yet', id: coming.id };
  }
  const own = OWN[edition]?.[word];
  // F#'s own names are said by a difference that lists the contract's words, not its own (N19).
  if (own !== undefined && contractId(edition) !== edition) return { names: own.names, id: listing(edition, word, ['language'])?.id };
  if (own === undefined) {
    return { names: [cased(word, edition)], id: listing(edition, word, ['language'])?.id };
  }
  const names = [...(own.instead ? [] : [word]), ...own.names].map((name) => cased(name, edition));
  return { names, id: listing(edition, own.names[0], ['language'])?.id };
}
