# Releasing proptastic

A release reaches three places, and once it's out on Maven Central it can never be changed or
removed: every module on Maven Central as `io.proptastic:<module>`, signed, with its sources and
javadoc; the Gradle plugin, `io.proptastic`, on the Gradle Plugin Portal; and its notes, written for
it ([Release notes](#release-notes)), as a GitHub release. So it's built and staged first, where it
can still be thrown away, and published with one approval, in that order. It's mutastic's release
([RELEASING.md](https://github.com/mutastic/mutastic/blob/main/RELEASING.md)), less what proptastic
doesn't ship: a CLI's archives, docs per release, and the hold on the next release.

Pushing the tag `vX.Y.Z` starts `.github/workflows/release.yml`. It checks the tag is the build's
version and CI passed on its commit on `main`, builds and signs what ships once, checks it
(`scripts/release-check.sh`), has the Plugin Portal check the plugin, uploads it to Central as a
deployment that isn't published, waits for Central to validate it, and makes a draft GitHub
release with the notes. Its run's summary, made by `.github/release-summary.sh`, says what the
approval will publish. Approving the `release` environment then publishes Central's deployment,
waits for repo1 to serve it, publishes the Gradle plugin and publishes the GitHub release.
Rejecting it drops the deployment. The calls to Central are `scripts/central.sh`, curl over the
Central Portal's [Publisher API](https://central.sonatype.org/publish/publish-portal-api/),
mutastic's script. A tag with anything after `X.Y.Z`, such as `v0.9.0-rc1`, starts nothing.

## What a release publishes

| Artifact | What it is |
| --- | --- |
| `io.proptastic:proptastic` | the library |
| `io.proptastic:proptastic-kotlin` | Kotlin's ways into it (its javadoc jar is empty, as Central allows) |
| `io.proptastic:proptastic-agent` | the optional Java agent, for `.threads(n)` |
| `io.proptastic:proptastic-fuzz` | fuzz's worker |
| `io.proptastic:proptastic-internet` | the internet module |
| `io.proptastic:proptastic-commands` | the commands in Java, for the build plugins |
| `io.proptastic:proptastic-gradle-plugin` | the Gradle plugin, and its marker `io.proptastic:io.proptastic.gradle.plugin` |
| `io.proptastic:proptastic-maven-plugin` | the Maven plugin |

Each has its jar, `-sources.jar`, `-javadoc.jar`, POM and Gradle module metadata, each signed
(`.asc`) with an MD5 and a SHA-1: 164 files. `checkCentralFiles` (in `check`) fails a build whose
release would upload more than 250, so four releases fit Central's monthly limit with room for a
fix, as mutastic's does. A new module is added to `scripts/release-check.sh`'s list and this table.

## Who does what

**Brian's**: the one-time setup ([Once](#once)), pushing the tag (`just release X.Y.Z`), and the
approval. Nothing else is done by hand. **Claude's**: everything else, the release commit and its
pull request, the checks, and what follows a failure before Central publishes. Agents never tag or
approve a release; asked to release, they prepare the release commit.

## Once

`scripts/release-check.sh` and the dry run need none of this. A real release needs all of it.
Bitwarden is the only place a secret is typed: `gh-secrets-bw` (from Brian's dotfiles-nix, with
`bw`, `gh` and `gpg` beside it) makes the signing key and sets GitHub from Bitwarden, and only
once every value checks out. [.github/secrets.yml](.github/secrets.yml) lists each environment's
secrets and the Bitwarden item each comes from, never a value.

1. **The namespace.** `io.proptastic` is verified on the
   [Central Portal](https://central.sonatype.com/publishing/namespaces). Done.
2. **Bitwarden.** `bw login` once; then, in the shell the next steps run in,
   `export BW_SESSION="$(bw unlock --raw)"`. The items go in the folder *tastic.releases*.
3. **The Central token,** typed into Bitwarden: in the Central Portal, *View Account*, then
   *Generate User Token*, and copy the username and password it shows into an item *Maven Central
   token*, as custom fields named `username` and `password`. It's not your Central Portal login,
   and the portal shows it once. Tokens belong to the account, not the namespace, so mutastic's
   manifest names the same item, and generating a new one may retire the old.
4. **The gradle.plugin.portal.key,** typed into Bitwarden: sign in at
   [plugins.gradle.org](https://plugins.gradle.org), generate a key and secret on your profile's
   *API Keys* tab, and copy them into an item *gradle.plugin.portal.key*, as custom fields `key`
   and `secret` (mutastic's too, being your account's). The portal reviews a plugin's first
   version by hand, usually in a few days, and asks for proof of `proptastic.io` with a DNS TXT
   record: add it beside Central's, and keep both.
5. **The signing key,** for proptastic's releases, used only by `stage`, which signs before the
   approval:
   ```sh
   gh-secrets-bw keygen proptastic --repo proptastic/proptastic --email "$EMAIL"
   ```
   No prompts: it makes the key in a folder of its own with a passphrase from Bitwarden, proves
   the key signs before saving it as *proptastic.signing.key* (the private key, passphrase,
   fingerprint, short id and revocation certificate), and sends the public key to both
   keyservers Central checks. keys.openpgp.org emails a link: follow it, or the key stays
   nameless there. Add the fingerprint it prints to [Signing keys](#signing-keys).
6. **The environments and their secrets.** `stage` builds, signs and uploads a release before the
   approval, so it has no reviewer; `release` publishes it, with you as its required reviewer.
   Each lets only `v*` tags deploy to it:
   ```sh
   gh-secrets-bw envs --repo proptastic/proptastic   # the environments, tag rule and reviewer
   gh-secrets-bw sync --repo proptastic/proptastic   # check, set, then prove
   ```
   `sync` checks everything first and sets nothing while anything is wrong, each problem with its
   fix: Bitwarden unlocked, every item and field there and one line, the key readable, its short
   id its own and the passphrase unlocking it, the key on a keyserver, and the environments as
   above. Then it sets each secret from Bitwarden and runs
   [secrets-check.yml](.github/workflows/secrets-check.yml) on a tag of `main` it deletes after,
   which signs with the key as gpg and Gradle do, has Central take the token and the Plugin Portal
   the key. `gh-secrets-bw check --repo proptastic/proptastic` checks without setting, and says
   which secrets are older than Bitwarden's. So `stage` has seven: `SIGNING_KEY`,
   `SIGNING_KEY_ID`, `SIGNING_KEY_PASSWORD`, `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`,
   `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`; `release` has the last four. A changed value
   is changed in Bitwarden, then synced again.
7. **Tags.** The tag ruleset `release tags` on `v*`, with you able to bypass it, is in place and
   active: only you can push a tag that starts a release.

## Each release

1. **The release commit** (Claude's). With `main` green, from `main` up to date:
   ```sh
   scripts/changelog.sh preview X.Y.Z   # the section, as it will read: read it
   $EDITOR release-notes/X.Y.Z.md       # the notes, from it (Release notes, below)
   just release-prepare X.Y.Z           # scripts/release-prepare.sh
   ```
   It refuses without the notes, the one file the tree may have that isn't committed. It makes
   `chore(release): version X.Y.Z` on a branch `release-X.Y.Z`, with the notes: the version set in
   `build.gradle.kts`, and moved everywhere proptastic's coordinates are typed (the README, the
   samples and the docs' copies of them, which VersionsTest and DocsTest hold to the build), and
   the entries in `changes/` gathered into `CHANGELOG.md` by `scripts/changelog.sh release X.Y.Z`
   (the first release makes `CHANGELOG.md`, as [changes/README.md](changes/README.md) says).
   Push it and open its pull request with that title. CI and the release's dry run run on it.
   Should `main` gain entries before it merges, close it, delete the branch and make it again.
2. **Merge it** once green: `.githooks/merge-pr --wait <number> <body file>`, the body ending
   with its trailer. Wait for CI on the push to `main` to pass on its commit: the release checks.
3. **The tag** (Brian's): `just release X.Y.Z` tags `main`'s head and pushes it, refusing when
   `main`'s build isn't X.Y.Z. By hand:
   ```sh
   git fetch origin && git tag vX.Y.Z origin/main && git push origin vX.Y.Z
   ```
   The release workflow starts. In some minutes it has checked, built, signed and uploaded the
   release, had Central validate it, and made the draft release; it stops before uploading if
   the tag isn't the build's version, CI didn't pass on the commit, the changelog has no `X.Y.Z`
   section, a secret is missing or a check fails.
4. **Read the summary** at the top of the run (`gh run watch`, or *Actions → Release*): the
   version and commit, the Central deployment and its components, its files against Central's
   limits, the notes, and links to the draft and the Central Portal.
5. **Approve once** (Brian's): *Review deployments → release → Approve*, or reject to drop the
   deployment. From the approval it publishes Central's deployment (up to about half an hour,
   then repo1), the Gradle plugin, then the GitHub release.
6. **The docs** (Brian's, or Claude's when asked): docs.proptastic.io is deployed by hand,
   `gh workflow run docs.yml --ref main -f release=true`, once Central serves the release.
7. **The Rust CLI's pins** (Claude's): add the release's jar SHA-256s to proptastic-rs's
   `crates/proptastic-cli/src/fuzz/jars.rs`, or the CLI won't fetch it from Central
   (proptastic-rs#137).

## Release notes

The changelog is the complete record: every change, said plainly and exactly. The release notes are
what a developer reads on the release's page: the few changes they'll feel, said warmly. So they're
written for each release, as `release-notes/X.Y.Z.md` in the release commit, and the release
publishes that file, never the changelog's section. `scripts/changelog.sh notes X.Y.Z` prints them,
with a link to the changelog's section after, and fails when the file is missing, has no item, or
names a pull request, an issue or a decision by number; `scripts/changelog.sh check` holds every
file in `release-notes/` to the same.

Write them from the changelog's section (`scripts/changelog.sh preview X.Y.Z`), for someone who
uses proptastic and has never seen this repository:

- **Benefit first, for something new.** Say what the reader can now do, not how it works, and vary
  the voice: "Now you can …", "Meet …", "Your failing test now …".
- **Before and after, for a fix.** "Previously …; now …".
- **Only shipped bugs.** A fix is in the notes only if its bug was in a release someone could
  install. A bug made and fixed between two releases gets no line, so compare with the release
  before this one, not with `main` last week.
- **Curated, not complete.** The changes a reader will feel, the most felt first; the changelog has
  the rest. Leave out what only someone working on proptastic sees.
- **Plain words.** No file names, issue or pull request numbers, decision numbers, contract ids or
  card names. Name a type, setting or command where the reader needs it to use the change.
- **Warm and short.** Each item is a bold headline of a few words, then one or two sentences. An
  optional sentence above the items can say what the release is about.

The same change, in both registers:

Changelog, `changes/fixes/pin-line-for-a-nested-record.md`:

```markdown
- **A record inside a list gets a pin line.** A counterexample such as `[new Trade(…)]` printed
  `pin it: .seed(0x…)`, as if it had no source form. It now prints
  `.example(List.of(new Trade("a", 1L, Side.BUY)))`.
```

Release notes, `release-notes/X.Y.Z.md`:

```markdown
- **Pin a failing list of records.** Previously a counterexample like `[new Trade(…)]` could only
  be pinned by its seed; now the failure prints the `.example(…)` that reproduces it, ready to
  paste into your test.
```

## The dry run

A pull request that changes how a release is made (the workflow, its scripts, a build file or
this page), or `gh workflow run release.yml --ref <branch>`, runs `release.yml`'s `dry-run` job
instead: no secrets, no environment, nothing uploaded. It builds what ships at the build's own
version, signs it with a key made for the run, checks it with `scripts/release-check.sh
--signed`, verifies every signature, tests `scripts/central.sh` against a stand-in for Central
(`scripts/test-central.sh`), and writes the approver's summary from a deployment that was never
made. Only the Plugin Portal's check needs the portal's key, so only a release runs it.

`just release-check X.Y.Z` runs the same check here, unsigned: the build's version is X.Y.Z, X.Y.Z
has its changelog, nothing in Java's adoption is pending for X.Y.Z or earlier, the docs the contract
asks of every edition hold as Java's adoption says (`scripts/docs-check.mjs java`, decision 184),
no side of the docs site is still coming for Java in X.Y.Z (`docs/scripts/check-editions.mjs
--release --edition java --version X.Y.Z`), every module above is built with its jars and POM, each
POM has what Central requires, and the release fits the limit. It writes nothing tracked. The Rust
and Swift editions run the same contract, docs and site checks for their own release, against
the contract they pin.

## When a step fails

Each job says what failed in its log. Whether to fix forward depends on whether Central has
published the release:

- **Before the approval** (`tested`, `stage`, `draft`), **or rejected:** nothing was published.
  The deployment is dropped (`stage` drops its own, `drop` the rest), and the draft and the tag
  were seen by no one. Fix the cause, delete them, and tag the fixed commit again, the same
  version:
  ```sh
  gh release delete vX.Y.Z --cleanup-tag --yes   # the draft, if there is one, and the tag
  git push origin :refs/tags/vX.Y.Z              # the tag, when there's no draft
  ```
  A failed `tested` needs no fix but a CI run on `main` that passes: run it again once one has.
- **Central publishing, or repo1 not serving it yet:** `scripts/central.sh` says which. Run the
  `publish` job again: a deployment already published isn't published twice.
- **After Central published it** (the Plugin Portal, or the GitHub release): the version is out
  and can't be changed, so don't delete anything. Run the failed job again (*Re-run failed
  jobs*), or do its part by hand:
  ```sh
  gh workflow run portal.yml --ref vX.Y.Z           # the Gradle plugin; approve it
  gh release edit vX.Y.Z --draft=false --latest     # the GitHub release
  ```
  If what was published is wrong, fix the cause and release `X.Y.Z+1`.

A deployment left behind is dropped with `scripts/central.sh drop <id>`, with
`MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD` set, or with *Drop* under *Deployments* in
the Central Portal.

## Signing keys

Every file on Central has a signature beside it (`.asc`). The key that signs proptastic's
releases, its user id ending *(proptastic release signing)*, is listed here once it's made ([Once](#once), step 5), with its
fingerprint, so anyone can check a file:
```sh
gpg --keyserver keyserver.ubuntu.com --recv-keys <fingerprint>
gpg --verify proptastic-X.Y.Z.jar.asc proptastic-X.Y.Z.jar
```
