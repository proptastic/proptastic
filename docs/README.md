# proptastic's docs

The docs site, in Astro Starlight. Its claim is that every example on it is real: each block of
code is code the build compiles and runs, and each output is what that code prints. A page that
drifts from the code fails the build, so a reader can paste anything they see and get what the
page says.

```sh
just docs         # the site at localhost:4321, reloading as you edit
just docs-build   # the site into docs/dist, failing on a broken link
just docs-output  # the captures and generated data again, from the code: read the diff
```

`just setup` installs the site's packages once per clone, and the headless Chromium the build
prints the cheatsheet's PDF with.

## Where each kind of content comes from

A page marks a block with a comment just above it, `{/* kind: names */}` (the root README, which
is Markdown, writes `<!-- kind: names -->`). The kind says where the block comes from and what
holds it:

| Block | Comes from | Held by |
|---|---|---|
| `snippet: name` | The region marked `// snippet: name` in `src/docs/java`, `sample-frameworks`, or the walkthroughs' TLA+ specs and Lean models | `DocsTest`: the block is the region exactly, and 80 columns or fewer |
| `output: Class#method` | What that property prints when it fails, with the seed its header names | `DocsTest`, which runs it |
| `passes: Class#method` | What that property prints when it passes, with seed `0x5eed` | `DocsTest` |
| `throws: Class#method` | The message of a run that fails other than with a counterexample | `DocsTest` |
| `capture: path` | A file a run wrote, such as a framework's output under Gradle or Maven | `DocsTest`; `just frameworks check` writes the framework captures again |
| Coloured output (`ansi`) | `src/data/colour/<class>.<method>.<seed>.ansi`, a run with `PROPTASTIC_COLOR=always` and that seed (`example` for none): one for each `output` and `passes` block that prints colour, which the site shows in the block's place (`src/lib/coloured-output.mjs`), and any a page imports itself | `DocsTest`: colour stripped, it's the block |
| The Settings page's table | `src/data/settings.json`, from the library's `Setting` table | `SettingsPageTest`, which also checks that every `PROPTASTIC_*` a page names exists |
| How sure's dots | `src/data/how-sure.json` | `PanelsTest` |

`just docs-output` writes the outputs, passes, errors, colour captures and data again from the
code. A hand-written block, such as a shell command, has no marker.

## Editions: a tab for each

A part of a page that each edition writes its own way is an `<EditionTabs>`, with a slot for each
edition in `src/editions.mjs`: `<div slot="java">` holds the Java blocks above, `<div
slot="rust">` the Rust edition's, `<div slot="swift">` the Swift edition's, and `<div
slot="csharp">` the C# edition's. Starlight syncs the tabs by the key `edition` and remembers the
choice in the browser, so a reader who picks Rust sees Rust on every page.

| Block | Comes from | Held by |
|---|---|---|
| `<RustSnippet name="…" />` | A `// snippet: name` region of proptastic-rs's docs crate (`docs/` there), whose tests compile and run it | proptastic-rs's tests; `docs.RustEditionTest`, that the name is in the pinned copy |
| `<RustOutput name="page/name" />` | What that crate's property printed, held there to a real run | The same |
| `<SwiftSnippet name="…" />` | A `// snippet: name` region of proptastic-swift's docs package (`docs/` there), whose tests compile and run it on Linux and on a Mac | proptastic-swift's tests; `docs.SwiftEditionTest`, that the name is in the pinned copy |
| `<SwiftOutput name="page/name" />` | What that package's property printed, held there to a real run, the same on both | The same |
| `<CSharpSnippet name="…" />` | A `// snippet: name` region of proptastic-dotnet's docs project (`docs/` there), whose tests compile and run it | proptastic-dotnet's tests; `docs.CSharpEditionTest`, that the name is in the pinned copy |
| `<CSharpOutput name="page/name" />` | What `dotnet test` printed for that project's property, held there to a real run | The same |
| `<FSharpSnippet name="fsharp-…" />` | The same example in F#, from the F# docs project beside it; `<CSharpOutput name="fsharp/page/name" />` is what it printed | The same |
| `<Coming edition="rust" slice="RD3" />` | A side not written yet: it says when it comes | `scripts/check-editions.mjs`, which lists every one |
| `<EditionOnly edition="java" difference="J4">` | A part only one edition has, such as Kotlin. `difference` names the contract's differences that say why, space-separated: one about this edition, or ones about every edition the part leaves out. The reader never sees the ids | The same, against `contract/v1.json` |
| `<Word name="atMost" />` | A contract word in shared prose, as the chosen edition spells it: `atMost`, `at_most`. `before` and `after` go inside its code: `<Word name="ofSize" before="." after="(…)" />` | The contract's words; a word an edition lacks fails the build |
| `<NewIn item="setting:PROPTASTIC_LOG" />` | A badge, `New in 1.3.0`, beside what an edition's latest release hasn't got | `scripts/check-new-in.mjs` |

Rust's come from `src/data/rust/rust.json`, the crate's export at the commit `src/data/rust/pin.json`
names: `scripts/pin-rust.sh [commit]` moves it, and refuses a pin that drops a name a page uses.
Swift's come from `src/data/swift/swift.json` the same way, moved by `scripts/pin-swift.sh
[commit]`, and C#'s from `src/data/csharp/csharp.json`, moved by `scripts/pin-csharp.sh [commit]`.
No page writes a ```` ```rust ````, ```` ```swift ```` or ```` ```csharp ```` block by hand.

### F#

F# is written by the C# edition, `of: 'csharp'` in `src/editions.mjs`: one contract, repository and
release between them, and a tab, a switch side, a cheatsheet and a vocabulary column of its own.

- **Write its side, `<div slot="fsharp">`,** wherever C#'s has C# in it: a snippet, an output, or a
  word called as C# spells it, `` `ForAll(…)` ``. Its samples are the C# ones' twins, `sort` and
  `fsharp-sort`, `sort/first` and `fsharp/sort/first`: the same example in natural F#.
- **Leave it out** where C#'s side says the same to its reader, such as a `dotnet` command. The tab
  shows C#'s.
- **A side not written yet** shows the C#, under a line that says so. `scripts/check-editions.mjs`
  lists each as `fsharp in-csharp`, and a release of C#'s fails while any is left. It isn't a
  `<Coming>`, as the C# still helps the reader.
- **An `<EditionOnly edition="csharp">`** is shown to a reader of F# too. Where the code in it
  differs, put `except="fsharp"` on C#'s and an `edition="fsharp"` one beside it.

proptastic.io's samples have the same switch, keeping the choice under the same key, Starlight's
`starlight-synced-tabs__edition`, with the label as the value. The two sites' storage is apart, so
a link from the site carries the choice, `?edition=rust`, and a script in the head
(`astro.config.mjs`) keeps it before the tabs are drawn.

The sidebar has the same choice as a switch above it (`src/components/EditionSwitch.astro`), a
side for each edition in `src/editions.mjs`. The pages are shared, so it opens the page's edition
tabs, and shows its `<EditionOnly>` parts, in place; a tab chosen on the page moves it. On a page
with neither it only keeps the choice, and says so. Without JavaScript it isn't shown.

`scripts/check-editions.mjs` runs before every build: each Java block must be in a tab group whose
every edition has a side, written or `<Coming>`, in an `<EditionOnly>`, or on a page marked as a
whole with `<Coming … page />`. It fails the build on one that isn't. As the contract's D8 asks
(decision 184), it also fails an `<EditionOnly>` whose `difference` isn't a contract difference
that says why, and a `<Coming>` whose slice isn't a card of an entry the contract has pending for
that edition, so every part one edition lacks is either explained or planned. A page that is one
edition's as a whole, such as Kotlin's, says so in its frontmatter, `editions: [java]` and
`difference: J4`. It lists every `<Coming>` by slice; `node scripts/check-editions.mjs --release` fails while any is left, but for an
edition the contract doesn't keep yet, such as Swift before its first release. A new edition is a
row in `src/editions.mjs`, and then a side, or a `<Coming>`, in every tab group.

### New in a release

The pages document main, and a reader installs an edition's latest release, so what main has
beyond it carries a badge, `New in 1.3.0`, shown to a reader who chose that edition. Where
`<Coming>` marks a side that isn't written, `<NewIn>` marks what's written but not released:
put `<NewIn item="…" />` beside the word, type, setting or decision, named as the contract's
`items` name them (`word:zones`, `setting:PROPTASTIC_MODEL_UNAVAILABLE_SKIP`, `decision:179`).
No page types the version. The badge works it out from the contract and
`src/data/released.json`, each edition's latest release and what the contract it was released
to has in that edition (`src/lib/released.mjs`): an item main has there and the release lacks
comes in `NEXT` (`src/editions.mjs`), and one an edition has pending comes in the release the
contract plans it for. `scripts/released.mjs` writes `released.json`: `scripts/release-prepare.sh`
runs it for Java, and `scripts/pin-rust.sh` and `scripts/pin-swift.sh` for their editions, so a
release empties its badges by itself. The Settings page and the vocabulary badge their own rows.
Until C#'s first release, the quickstart's C# side opens with a notice that C# arrives in 1.4.0
and how to use a clone meanwhile: nothing empties that, so the pull request that pins C#'s 1.4.0
removes it, and makes the step install from NuGet as Install does.

Nothing runs those for a Rust or Swift release, which happens in its own repository, so every night
`.github/workflows/docs-lag.yml` checks the site against each edition's latest release tag
(`scripts/docs-lag.mjs`): `released.json` names it, each pin under `src/data` (Rust's and Swift's
exports, and the command's declarations) was taken at or after it, and each edition's API reference
serves for it, where the contract has that reference published. While anything lags, one issue,
labelled `docs-lag`, says what, rewritten each night and closed once nothing does
(`scripts/docs-lag.sh`). `node scripts/docs-lag.mjs` runs the same check here.

`scripts/check-new-in.mjs` runs before every build. It fails on a page that names such an item,
a setting by its variable, a word called (`zones(`) or alone in code, a type in code or a decision
by its number, without a `<NewIn>` for it; on a `<NewIn>` naming no item of the contract's; and
while `released.json`'s Java release isn't the build's version. It lists every item some latest
release lacks, and each `<NewIn>` that shows nothing now, which can come out.

A reader who chose Rust never sees the Java tab, so each side reads on its own: the same script
fails on a side that names another edition, calls itself "the Rust edition" or opens "In Rust", and
on shared prose that says "in Java" or "the Rust edition". Say what it does; a sentence true of one
edition goes in the tabs, or an `<EditionOnly>`. Comparisons belong on Editions, the vocabulary
and Language types, which it leaves alone.

Shared prose, outside the tabs and `<EditionOnly>` parts, is every reader's, so it fails too (D8)
where it spells a contract word one edition's way, `atMost` or `at_most`, in prose, in code or in
a hand-written block: `<Word name="atMost" />` shows each reader their edition's spelling. And it
fails on a paragraph that names one edition's toolchain without the others', Gradle with no cargo
or SwiftPM beside it, each edition's `tools` in `src/editions.mjs`: say it for every build, or put
it in the tabs.

## Where things are

- `src/content/docs/`: the pages, one `.mdx` file each; the sidebar is in `astro.config.mjs`.
- `src/components/`: the pages' own components, such as the Settings tables and How sure's input
  space.
- `src/data/`: what the build writes for the pages to render.
- `src/grammars/`: TextMate grammars for TLA+, PlusCal and TLC configs, from vscode-tlaplus.
- `ec.config.mjs`: Expressive Code, the code blocks' styling.
- `../src/docs/java/`: the code the pages show, and the tests that hold them.
- `src/lib/cheatsheet-pdf.mjs`: the cheatsheet's PDFs. Once the site is built, it serves `dist`
  locally and prints `/cheatsheet/` with Playwright's headless Chromium, pinned in
  `package.json`, through `src/styles/cheatsheet-print.css`, for each edition, on A4 and US
  Letter, into `dist/cheatsheet/` (`src/lib/cheatsheet-files.mjs` names them). So each PDF is
  always the page as served. The build fails if any takes more than three pages, or ends on a
  page under half full, or if Chromium isn't installed: `npx playwright install --only-shell
  chromium` here, which `just setup` runs.

## Serving docs.proptastic.io

The site is served at `https://docs.proptastic.io/`, each page at its path under it
(`/reference/run/`, `/concepts/how-sure-is-a-pass/`). The library's `why:` line (`Guides.DOCS`),
the CLI's `--help` and the site's sitemap and canonical links all say that address, and
`GuidesTest` holds the library's line to a page the site has. Links between pages are
root-relative, so a preview on another address works too.

The site counts its visits with Umami, cookie-free, as docs.mutastic.io does: `astro.config.mjs`
loads Umami's script, counting only on docs.proptastic.io, never a preview, and nothing from a
browser that sends Do Not Track; and its recorder, for replays and heatmaps of a sample of
sessions, every form input masked, which records nothing where the script counts nothing. The
cheatsheet's download buttons count as a `cheatsheet-pdf` event with the paper and the edition. The Privacy page
(`src/content/docs/privacy.md`, linked under every page's footer) tells readers all of this, so a
change to what's recorded changes it too.

`.github/workflows/docs.yml` deploys it, on Cloudflare Pages, as mutastic's `docs.yml` deploys
docs.mutastic.io: main and each pull request that changes the docs to a preview,
`<branch>.proptastic-docs.pages.dev`, and a run by hand, `gh workflow run docs.yml -f
release=true`, to the production branch, `release`, which is docs.proptastic.io. Until the
secrets below are set it builds the site, skips the deploy with a notice saying why, and passes,
so CI stays green; a pull request from a fork, which isn't given secrets, does the same. What it
needs, once, on Cloudflare and GitHub:

1. **A Cloudflare Pages project**, `proptastic-docs`, whose production branch is `release`:
   ```sh
   npx wrangler pages project create proptastic-docs --production-branch=release
   ```
2. **Two repository secrets** on proptastic/proptastic: `CLOUDFLARE_ACCOUNT_ID`, from the
   account's overview page, and `CLOUDFLARE_API_TOKEN`, a token with *Cloudflare Pages: Edit*.
   The next run of the workflow deploys.
3. **The domain**: add `docs.proptastic.io` under the project's *Custom domains* first, then
   its DNS record, a `CNAME` from `docs` to `proptastic-docs.pages.dev`. In that order: a record
   pointing at a project that doesn't know the domain yet gives a 522 error.
