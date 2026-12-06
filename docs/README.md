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

## Where things are

- `src/content/docs/`: the pages, one `.mdx` file each; the sidebar is in `astro.config.mjs`.
- `src/components/`: the pages' own components, such as the Settings tables and How sure's input
  space.
- `src/data/`: what the build writes for the pages to render.
- `src/grammars/`: TextMate grammars for TLA+, PlusCal and TLC configs, from vscode-tlaplus.
- `ec.config.mjs`: Expressive Code, the code blocks' styling.
- `../src/docs/java/`: the code the pages show, and the tests that hold them.
- `src/lib/cheatsheet-pdf.mjs`: the cheatsheet's PDF. Once the site is built, it serves `dist`
  locally and prints `/cheatsheet/` with Playwright's headless Chromium, pinned in
  `package.json`, through `src/styles/cheatsheet-print.css`, on A4 and US Letter, into
  `dist/cheatsheet/`. So the PDF is always the page as served. The build fails if either paper
  takes more than two pages, or if Chromium isn't installed: `npx playwright install
  --only-shell chromium` here, which `just setup` runs.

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
cheatsheet's download buttons count as a `cheatsheet-pdf` event with the paper. The Privacy page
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
