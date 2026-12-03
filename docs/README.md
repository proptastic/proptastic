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

`just setup` installs the site's packages once per clone.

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

## Until the site has an address

The site has no domain yet. The library's `why:` line points at the pages' source on GitHub,
which renders each one (`Guides.DOCS`), and links between pages are root-relative, so they work
on whichever address the site gets.
