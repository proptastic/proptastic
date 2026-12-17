// The editions the docs show a tab for, the home edition first: its side is the page as it always
// was. A new edition is a row here; EditionTabs then gives every tabbed part a tab for it, and
// scripts/check-editions.mjs fails the build on each part whose side for it isn't written, or
// marked as coming with <Coming edition="…" slice="…" />. An edition not released yet names the
// release it first comes in, `first`, which its coming parts say where the contract plans none.
export const EDITIONS = [
  { id: 'java', label: 'Java' },
  { id: 'rust', label: 'Rust' },
  { id: 'swift', label: 'Swift', first: '1.2.0' },
];

/** The home edition's id. */
export const HOME = EDITIONS[0].id;

/**
 * The kept editions' next release, the one `scripts/check-editions.mjs --release` checks: a coming
 * part whose slice the contract defers past it doesn't stop it. A coming part never says it: its
 * release is the contract's, the marker's or the edition's first, or none.
 */
export const NEXT = '1.3.0';

/** The browser's stored choice, shared with proptastic.io: Starlight's own key for the synced tabs. */
export const STORED = 'starlight-synced-tabs__edition';
