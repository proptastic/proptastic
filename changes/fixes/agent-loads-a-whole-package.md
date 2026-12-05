- **The agent rewrites a whole package without breaking its loading.** Naming a package whose code
  makes its own subclasses, `timed ? new TimedBoard() : new GameBoard()`, failed the run with
  `LinkageError: attempted duplicate class definition for GameBoard`: to write the method's stack
  maps the rewriter loaded `TimedBoard`, which loaded `GameBoard` again from inside its own loading.
  It now reads what it needs to know of a class from the class's file, loading nothing, so a
  package's interfaces, records, sealed hierarchies and classes load in any order (decision 65).
