- **A record in a package your module doesn't open says what to add.** `any(Line.class)` failed
  with Java's own reflection error; it now names the `opens` line for `module-info.java`. A failure
  that shows such a record prints it by its `toString`, where the report itself used to fail.
