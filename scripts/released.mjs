#!/usr/bin/env node
// Writes each named edition's latest release into docs/src/data/released.json: its version, the
// proptastic commit whose contract it was released to, and what that contract has in the edition
// (docs/src/lib/released.mjs's `surface`). The docs badge what main has beyond it, <NewIn>, so a
// reader who installs the release knows what it hasn't got; a release moves it, and the badges for
// what it brings show nothing.
//
// - java: the version build.gradle.kts declares, its tag's contract; before the tag exists, as
//   scripts/release-prepare.sh runs it in the release commit, the contract in the tree.
// - rust, swift: the edition's latest GitHub release, and the contract its tag pins
//   (contract/pin.json there), as scripts/pin-rust.sh and scripts/pin-swift.sh run it. It needs
//   `gh`, signed in with access to the edition's repository.
//
//   node scripts/released.mjs <edition>…
import { execFileSync } from 'node:child_process';
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { surface } from '../docs/src/lib/released.mjs';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const file = join(root, 'docs/src/data/released.json');
const REPOSITORIES = { rust: 'proptastic/proptastic-rs', swift: 'proptastic/proptastic-swift' };

const run = (command, args) => execFileSync(command, args, { cwd: root, encoding: 'utf8' });
const raw = (repository, path, ref) =>
  run('gh', ['api', '-H', 'Accept: application/vnd.github.raw', `repos/${repository}/contents/${path}?ref=${ref}`]);

/** Java's latest release: the build's version, and the contract at its tag, or the tree's. */
function java() {
  const build = readFileSync(join(root, 'build.gradle.kts'), 'utf8');
  const release = /^version = "(?<version>[^"]+)"$/m.exec(build)?.groups.version;
  if (!release) throw new Error('build.gradle.kts declares no version = "…"');
  let commit;
  try {
    commit = run('git', ['rev-parse', '--verify', '--quiet', `v${release}^{commit}`]).trim();
  } catch {
    // The release being prepared: its tag comes once it merges, at the tree's contract.
    return { release, contract: 'the release commit', text: readFileSync(join(root, 'contract/v1.json'), 'utf8') };
  }
  return { release, contract: commit, text: run('git', ['show', `${commit}:contract/v1.json`]) };
}

/** Another edition's latest release, and the contract its tag pins. */
function pinned(edition) {
  const repository = REPOSITORIES[edition];
  if (!repository) throw new Error(`released: no edition '${edition}': java, rust or swift`);
  const tag = run('gh', ['api', `repos/${repository}/releases/latest`, '--jq', '.tag_name']).trim();
  const { commit } = JSON.parse(raw(repository, 'contract/pin.json', tag));
  return {
    release: tag.replace(/^v/, ''),
    contract: commit,
    text: raw('proptastic/proptastic', 'contract/v1.json', commit),
  };
}

const editions = process.argv.slice(2);
if (editions.length === 0) {
  console.error('usage: node scripts/released.mjs <edition>…');
  process.exit(2);
}
const released = JSON.parse(readFileSync(file, 'utf8'));
for (const edition of editions) {
  const { release, contract, text } = edition === 'java' ? java() : pinned(edition);
  released[edition] = { release, contract, surface: surface(JSON.parse(text), edition) };
  const at = /^[0-9a-f]{40}$/.test(contract) ? contract.slice(0, 7) : contract;
  console.log(`released: ${edition} ${release}, at the contract of ${at}`);
}
writeFileSync(file, `${JSON.stringify(released, null, 2)}\n`);
