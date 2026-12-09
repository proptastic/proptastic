# Contributing to proptastic

Thanks for helping. Bug reports, ideas and pull requests are all welcome.

## Reporting a bug or asking for something

Open an [issue](https://github.com/proptastic/proptastic/issues/new/choose). For a bug, the form
asks for what helps most: proptastic's version, how you ran the property (Gradle, Maven or the
`proptastic` command), your JDK, and what it printed. The failure's seed, and a small property
that shows the problem, are best of all.

For a security problem, don't open an issue: see [SECURITY.md](SECURITY.md).

Everyone taking part in issues, pull requests and discussions agrees to the
[Code of Conduct](CODE_OF_CONDUCT.md). To report a breach of it, see its
[Enforcement](CODE_OF_CONDUCT.md#enforcement) section.

## Setting up

You need a JDK to run Gradle, which fetches the JDKs the build uses, and
[just](https://just.systems) 1.59.0 or later. The docs need Node 24.

```sh
git clone https://github.com/proptastic/proptastic.git
cd proptastic
just setup
just check
```

`just setup` turns on the commit message hook and installs the docs site's packages, once per
clone. `just check` runs everything a pull request needs to pass: the checks, the tests and the
coverage floor. `just start-here` says where things are, and `just` lists every verb.

## Making a change

- **Follow [AGENTS.md](AGENTS.md):** the conventions the code is held to, and why.
- **Tests:** a change in behaviour comes with a test that fails without it.
- **The changelog:** a change someone using proptastic would notice gets an entry, as a file of
  its own in `changes/<section>/` ([changes/README.md](changes/README.md)). Don't edit
  `CHANGELOG.md`: a release gathers the files into it.
- **Names:** a public name that changes changes in `VOCABULARY.md` and `contract/v1.json`
  together.

## Pull requests

- One change per pull request, with a description of what it changes and why. The template asks.
- CI must pass.

## Commit messages

[Conventional Commits](https://www.conventionalcommits.org) and 50/72, as
[AGENTS.md](AGENTS.md) says: `type(scope): subject` in at most 50 characters, imperative and lower
case, then a blank line and a body wrapped at 72 that says why. `.githooks/commit-msg` checks each
message as you commit, and CI checks every new commit.

A pull request is squash-merged, and its title and " (#<number>)" become the subject on `main`,
so keep the title to 50 less that suffix: CI checks it. Merge with `just merge <number>
[body-file]` (`.githooks/merge-pr`), not `gh pr merge` by hand.

## Licence

proptastic is under the [Apache License 2.0](LICENSE). Contributions are accepted under the same
licence: by opening a pull request, you agree yours is offered under it.
