import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { contractId, EDITIONS } from '../editions.mjs';
import { cased as spell, OWN as NAMES } from '../lib/words.mjs';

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

/**
 * C#'s differences that aren't F#'s: a word F# has a form of its own for, which a difference of its
 * own says, or what Unity needs, which compiles no F#. The contract files both languages' under
 * `csharp`, whose edition writes them.
 */
const CSHARP_ALONE = ['N1', 'N11', 'N13', 'N15', 'N24', 'N25', 'N26', 'N27'];
for (const id of CSHARP_ALONE) {
  if (!contract.differences.some((difference) => difference.id === id && !difference.retired)) {
    throw new Error(`contract.ts says ${id} is C#'s alone, and the contract has no such difference`);
  }
}

/** The languages a difference is about, by id, in the tabs' order: F#'s own open `In F#, `. */
export function languages(difference: Difference): string[] {
  if (difference.each) return EDITIONS.map(({ id }) => id);
  const editions = difference.editions ?? [];
  const alone = difference.summary.startsWith('In F#, ') ? 'fsharp' : CSHARP_ALONE.includes(difference.id) ? 'csharp' : undefined;
  return EDITIONS.filter(({ id }) => {
    const edition = contractId(id);
    return editions.includes(edition) && (edition !== 'csharp' || alone === undefined || alone === id);
  }).map(({ id }) => id);
}

/**
 * Where the Vocabulary page has a difference for a reader of `language`: its id, or, in the part of
 * a language after the first it's about, its id and the language's.
 */
export const anchor = (difference: Difference, language: string): string =>
  difference.each || languages(difference)[0] === language ? difference.id : `${difference.id}-${language}`;

/** Which languages a difference is about, by name: `Each edition`, or `Rust and Swift`. */
export function whose(difference: Difference): string {
  if (difference.each) return 'Each edition';
  const names = languages(difference).map((id) => EDITIONS.find((edition) => edition.id === id)?.label ?? id);
  return names.length > 1 ? `${names.slice(0, -1).join(', ')} and ${names.at(-1)}` : (names[0] ?? '');
}

/**
 * A word as an edition writes it: `forAll`, `for_all` where its casing is snake_case, `ForAll` where
 * it's PascalCase. F#'s are camelCase (N16), which the contract says in words, not in its casing.
 */
export const cased = (word: string, edition: string): string => spell(contract, word, edition);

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

/** An edition's own names for a word, by edition and word: src/lib/words.mjs. */
export const OWN: Record<string, Record<string, { names: string[]; instead: boolean }>> = NAMES;

/** The release the contract plans a board card for in an edition, if a pending entry names it. */
export function cardTarget(edition: string, card: string): string | undefined {
  return Object.values(contract.editions[edition]?.adoption ?? {}).find(
    (adoption) => adoption.state === 'pending' && adoption.cards?.includes(card),
  )?.target;
}

/** The difference still held about `language`, of one of `kinds`, whose items list `word:<item>`. */
export function listing(language: string, item: string, kinds: string[]): Difference | undefined {
  return contract.differences
    .filter(holds)
    .find(
      (difference) =>
        kinds.includes(difference.kind ?? '') &&
        languages(difference).includes(language) &&
        (difference.items ?? []).includes(`word:${item}`),
    );
}

/** What an edition's cell shows for a word: its names, or why it has none, and the difference's anchor. */
export function cell(word: string, edition: string): { names: string[]; note?: string; id?: string } {
  const link = (difference?: Difference) => difference && anchor(difference, edition);
  const lacks = listing(edition, word, ['absent']);
  if (lacks) return { names: [], note: 'not in this edition', id: link(lacks) };
  const coming = listing(edition, word, ['pending']);
  if (coming) {
    const release = target(edition, coming.id);
    return { names: [], note: release ? `coming in ${release}` : 'not yet', id: link(coming) };
  }
  const own = OWN[edition]?.[word];
  // F#'s own names are said by a difference that lists the contract's words, not its own (N19).
  if (own !== undefined && contractId(edition) !== edition) return { names: own.names, id: link(listing(edition, word, ['language'])) };
  if (own === undefined) {
    return { names: [cased(word, edition)], id: link(listing(edition, word, ['language'])) };
  }
  const names = [...(own.instead ? [] : [word]), ...own.names].map((name) => cased(name, edition));
  return { names, id: link(listing(edition, own.names[0], ['language'])) };
}
