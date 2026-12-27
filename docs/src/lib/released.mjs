// What each edition's latest release has, and so what the pages, which document main, show that a
// reader who installs that release hasn't got yet. src/data/released.json holds each edition's
// latest release, the proptastic commit whose contract it was released to, and `surface` of that
// contract for the edition: scripts/released.mjs writes it, from the release's own tag, when Java
// prepares a release (scripts/release-prepare.sh) and when the Rust or Swift docs are pinned
// (scripts/pin-rust.sh, scripts/pin-swift.sh). An item main's contract has, and an edition's
// release lacked, arrives in the next release, or in the one the contract plans its pending
// difference for: <NewIn item="…" /> says so with a badge, and scripts/check-new-in.mjs fails a
// page that names such an item without one. Once a release has it, its badge shows nothing.

/**
 * What an edition has in a contract, as the contract's `items` name them: `word:zones`,
 * `type:Bound`, `setting:PROPTASTIC_LOG`; and `decisions`, the last decision's number, as every
 * decision up to it is in. A planned word is in no edition, and a word or setting an absent
 * difference, or a pending one the edition hasn't implemented, lists is not in that edition.
 */
export function surface(contract, edition) {
  const known = surfaces.get(contract) ?? new Map();
  surfaces.set(contract, known);
  if (!known.has(edition)) known.set(edition, worked(contract, edition));
  return known.get(edition);
}

/** Each contract's surfaces, by edition: a page's badges ask for the same ones again and again. */
const surfaces = new WeakMap();

function worked(contract, edition) {
  const lacking = new Set(
    (contract.differences ?? [])
      .filter((difference) => !difference.retired && (difference.editions ?? []).includes(edition))
      .filter((difference) => difference.kind === 'absent' || (difference.kind === 'pending' && adoption(contract, edition, difference.id)?.state !== 'implemented'))
      .flatMap((difference) => difference.items ?? []),
  );
  const names = [
    ...(contract.words ?? []).filter(({ status }) => status !== 'planned').map(({ word }) => `word:${word}`),
    ...(contract.types ?? []).map(({ type }) => `type:${type}`),
    ...(contract.settings?.variables ?? []).map(({ variable }) => `setting:${variable}`),
  ];
  return {
    decisions: Math.max(0, ...(contract.decisions ?? []).map(({ id }) => id)),
    names: names.filter((name) => !lacking.has(name)).sort(),
  };
}

function adoption(contract, edition, id) {
  return contract.editions?.[edition]?.adoption?.[id];
}

/** Whether an item is in a surface: a name it lists, or a decision up to its last. */
function has(seen, item) {
  const decision = /^decision:(?<id>\d+)$/.exec(item);
  return decision ? Number(decision.groups.id) <= seen.decisions : seen.names.includes(item);
}

/** Every item main's contract names: its words, types, settings and decisions, and pending items. */
export function items(contract) {
  return [
    ...(contract.words ?? []).map(({ word }) => `word:${word}`),
    ...(contract.types ?? []).map(({ type }) => `type:${type}`),
    ...(contract.settings?.variables ?? []).map(({ variable }) => `setting:${variable}`),
    ...(contract.decisions ?? []).map(({ id }) => `decision:${id}`),
  ];
}

/**
 * The editions whose latest release lacks `item`, each with the release it arrives in: `next`
 * where main's contract has it in that edition, else the release a pending difference listing it
 * is planned for there. An edition with no release in `released`, one where `item` never comes
 * (an absent difference), and one where nothing plans when it comes, aren't listed: a page says
 * those another way (<Coming>, the vocabulary's notes).
 */
export function arrivals(item, { contract, released, editions, next }) {
  return editions.flatMap(({ id, label }) => {
    const release = released[id];
    if (release === undefined || has(release.surface, item)) return [];
    if (has(surface(contract, id), item)) return [{ edition: id, label, release: next, latest: release.release }];
    const planned = plannedFor(contract, id, item);
    return planned ? [{ edition: id, label, release: planned, latest: release.release }] : [];
  });
}

/** The release a pending difference listing `item` for `edition` is planned for there, if any. */
function plannedFor(contract, edition, item) {
  const pending = (contract.differences ?? []).find(
    (difference) =>
      !difference.retired &&
      difference.kind === 'pending' &&
      (difference.editions ?? []).includes(edition) &&
      (difference.items ?? []).includes(item),
  );
  const planned = pending && adoption(contract, edition, pending.id);
  return planned?.state === 'pending' ? planned.target : undefined;
}

/** Every item some edition's latest release lacks, with its arrivals. */
export function unreleased(context) {
  const named = new Set([...items(context.contract), ...pendingItems(context.contract)]);
  return new Map(
    [...named].map((item) => [item, arrivals(item, context)]).filter(([, found]) => found.length > 0),
  );
}

function pendingItems(contract) {
  return (contract.differences ?? [])
    .filter(({ kind, retired }) => kind === 'pending' && !retired)
    .flatMap(({ items: listed }) => listed ?? [])
    .filter((item) => /^(?:word|type|setting):/.test(item));
}

/** A word as Rust writes it: `in_base64` for `inBase64`. */
const snake = (word) => word.replace(/(?<lower>[a-z0-9])(?<upper>[A-Z])/g, '$<lower>_$<upper>').toLowerCase();

const escaped = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/**
 * How a page names an item, as a pattern: a setting by its variable; a word called, `zones(`, or
 * in code alone, `` `zones` ``, in its camel or snake case, or by a <Word>; a type in code,
 * `` `Bound` ``; a decision by its number, `decision 179` or `decisions 178 and 179`.
 */
export function naming(item) {
  const { kind, name } = /^(?<kind>[a-z]+):(?<name>.+)$/.exec(item).groups;
  switch (kind) {
    case 'setting':
      return new RegExp(`\\b${escaped(name)}\\b`);
    case 'word': {
      const forms = [...new Set([name, snake(name)])].map(escaped).join('|');
      return new RegExp(`(?<![\\w])(?:${forms})\\(|\`\\.?(?:${forms})\`|<Word name="${escaped(name)}"`);
    }
    case 'type':
      return new RegExp(`\`${escaped(name)}\\b`);
    case 'decision':
      return new RegExp(`\\b[Dd]ecisions?\\s+(?:\\d+(?:,\\s+|\\s+and\\s+))*${escaped(name)}\\b`);
    default:
      throw new Error(`'${item}' isn't an item a page can name: word:, type:, setting: or decision:`);
  }
}

/** What a badge says, `New in 1.3.0`, and its title, which says the release it isn't in. */
export function said({ label, release, latest }) {
  return {
    text: `New in ${release}`,
    title: `Not in proptastic for ${label} ${latest}, the latest release: it comes in ${release}`,
  };
}
