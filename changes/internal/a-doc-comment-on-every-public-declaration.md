- **Every public declaration has a doc comment, and Checkstyle fails one without.** The Javadoc
  each module publishes had 187 public types, methods, constructors, fields and enum constants with
  no comment, such as the settings' constants and the CLI's exit codes. Each has one now, and
  `MissingJavadocType`, `MissingJavadocMethod` and `JavadocVariable` fail a new one in `check`, as
  Rust's `missing_docs` and Swift's lint do. They ask for the comment alone: no `@param` or
  `@return` that repeats the signature.
