- **A release's GitHub notes are written for the reader.** They were its section of CHANGELOG.md,
  every change in the words of someone working on proptastic. Each release now publishes
  `release-notes/X.Y.Z.md` instead, a few highlights written in the release commit, benefit first
  and with no pull request or decision numbers, then a link to the changelog's section.
  `scripts/changelog.sh notes` fails without them, so `release-prepare` and the release workflow
  stop before anything is made; RELEASING.md's "Release notes" says how to write them.
