# Releasing proptastic

A release reaches three places, and once it's out on Maven Central it can never be changed or
removed: every module on Maven Central as `io.proptastic:<module>`, signed, with its sources and
javadoc; the Gradle plugin, `io.proptastic`, on the Gradle Plugin Portal; and its notes as a
GitHub release. So it's built and staged first, where it can still be thrown away, and published
with one approval, in that order. It's mutastic's release
([RELEASING.md](https://github.com/mutastic/mutastic/blob/main/RELEASING.md)), less what
proptastic doesn't ship: a CLI's archives, docs per release, and the hold on the next release.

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

1. **The namespace.** `io.proptastic` is verified on the
   [Central Portal](https://central.sonatype.com/publishing/namespaces). Done.
2. **A Central token.** In the Central Portal, *View Account*, then *Generate User Token*. Keep the
   username and password it shows for step 4. It's not your Central Portal login, and the portal
   shows it once. Tokens belong to the account, not the namespace: mutastic's token works here
   too, if it's still the account's latest, and generating a new one may retire it.
3. **A signing key,** for proptastic's releases, used only by the `stage` environment, which
   signs before the approval:
   ```sh
   brew install gnupg
   # Your address is in $EMAIL. Give it a passphrase when asked: it protects the private key
   # wherever a copy of it sits. Loopback asks in the terminal itself, as gpg's own box needs a
   # taller window than an editor's terminal pane ("Screen or window too small").
   gpg --pinentry-mode loopback --quick-gen-key "proptastic releases <$EMAIL>" rsa4096 sign 3y
   # Its fingerprint, the 40 hex digits, and the short id Gradle takes, the last 8
   FPR=$(gpg --list-secret-keys --with-colons "proptastic releases" | awk -F: '/^fpr/ {print $10; exit}')
   KEY=${FPR: -8}
   echo "$FPR $KEY"   # stop here if it's blank
   # Central checks signatures against public keyservers.
   gpg --keyserver keyserver.ubuntu.com --send-keys "$FPR"
   gpg --keyserver keys.openpgp.org --send-keys "$FPR"   # emails a link: follow it
   ```
   Back up the private key and its revocation certificate (`~/.gnupg/openpgp-revocs.d/`), and add
   its fingerprint to [Signing keys](#signing-keys).
4. **Two environments and their secrets.** `stage` builds, signs and uploads a release before the
   approval, so it has no reviewer; `release` publishes it, and has you as its required reviewer
   already. Each lets only `v*` tags deploy to it. `stage` is new, and `release` lets any branch
   deploy today:
   ```sh
   for env in stage release; do
     gh api -X PUT repos/proptastic/proptastic/environments/$env \
       -F 'deployment_branch_policy[protected_branches]=false' -F 'deployment_branch_policy[custom_branch_policies]=true'
     gh api -X POST repos/proptastic/proptastic/environments/$env/deployment-branch-policies -f name='v*' -f type=tag
   done
   ```
   The PUT keeps `release`'s required reviewer. Then the secrets, the names mutastic's are:
   ```sh
   # In the shell that set FPR and KEY in step 3: unset, the export below would take every
   # secret key you have. Check the passphrase first; this prints only the header line.
   [ -n "$FPR" ] && gpg --pinentry-mode loopback --armor --export-secret-keys "$FPR" | head -1
   # want: -----BEGIN PGP PRIVATE KEY BLOCK-----. gh saves whatever reaches it, even a failed
   # export, so set the secret only once that line shows. It goes straight from gpg to GitHub.
   gpg --pinentry-mode loopback --armor --export-secret-keys "$FPR" | gh secret set SIGNING_KEY --env stage --repo proptastic/proptastic
   gh secret set SIGNING_KEY_ID --env stage --repo proptastic/proptastic --body "$KEY"   # the short id
   # These prompt, so the values stay out of shell history.
   gh secret set SIGNING_KEY_PASSWORD --env stage --repo proptastic/proptastic   # the key's passphrase
   for env in stage release; do
     gh secret set MAVEN_CENTRAL_USERNAME --env $env --repo proptastic/proptastic  # the token's username
     gh secret set MAVEN_CENTRAL_PASSWORD --env $env --repo proptastic/proptastic  # the token's password
     gh secret set GRADLE_PUBLISH_KEY --env $env --repo proptastic/proptastic      # step 5
     gh secret set GRADLE_PUBLISH_SECRET --env $env --repo proptastic/proptastic   # step 5
   done
   ```
   So `stage` has seven: `SIGNING_KEY`, `SIGNING_KEY_ID`, `SIGNING_KEY_PASSWORD`,
   `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `GRADLE_PUBLISH_KEY` and
   `GRADLE_PUBLISH_SECRET`; `release` has the last four. The release's `stage` job stops before
   building if one is missing, naming it.
5. **The Gradle Plugin Portal.** Sign in at [plugins.gradle.org](https://plugins.gradle.org), and
   on your profile's *API Keys* tab generate a key and secret, for step 4 (mutastic's work too,
   being your account's). Both environments have them: the portal checks the plugin
   (`publishPlugins --validate-only`) in `stage` with the key it publishes with in `release`. The
   portal reviews a plugin's first version by hand, usually in a few days, and asks for proof of
   `proptastic.io` with a DNS TXT record: add it beside Central's, and keep both.
6. **Tags.** The tag ruleset `release tags` on `v*`, with you able to bypass it, is in place and
   active: only you can push a tag that starts a release.

## Each release

1. **The release commit** (Claude's). With `main` green, from `main` up to date:
   ```sh
   scripts/changelog.sh preview X.Y.Z   # the section, as it will read: read it
   just release-prepare X.Y.Z           # scripts/release-prepare.sh
   ```
   It makes `chore(release): version X.Y.Z` on a branch `release-X.Y.Z`: the version set in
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

## The dry run

A pull request that changes how a release is made (the workflow, its scripts, a build file or
this page), or `gh workflow run release.yml --ref <branch>`, runs `release.yml`'s `dry-run` job
instead: no secrets, no environment, nothing uploaded. It builds what ships at the build's own
version, signs it with a key made for the run, checks it with `scripts/release-check.sh
--signed`, verifies every signature, tests `scripts/central.sh` against a stand-in for Central
(`scripts/test-central.sh`), and writes the approver's summary from a deployment that was never
made. Only the Plugin Portal's check needs the portal's key, so only a release runs it.

`just release-check X.Y.Z` runs the same check here, unsigned: the build's version is X.Y.Z, X.Y.Z
has its changelog, every module above is built with its jars and POM, each POM has what Central
requires, and the release fits the limit. It writes nothing tracked.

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
releases, *proptastic releases*, is listed here once it's made ([Once](#once), step 3), with its
fingerprint, so anyone can check a file:
```sh
gpg --keyserver keyserver.ubuntu.com --recv-keys <fingerprint>
gpg --verify proptastic-X.Y.Z.jar.asc proptastic-X.Y.Z.jar
```
