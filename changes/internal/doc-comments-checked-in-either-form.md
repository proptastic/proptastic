- **`checkDocComments` holds every public declaration to a doc comment.** Checkstyle reads only
  `/** … */`, so it can't see a Markdown comment: `checkDocComments` reads either form as javac
  does, and fails a public declaration with none, as Checkstyle's three checks did.
