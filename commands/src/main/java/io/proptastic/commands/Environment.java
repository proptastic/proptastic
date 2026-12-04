package io.proptastic.commands;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * Where a command runs: the variables it sees, the build's own included, and the directory a
 * person typed it from, which paths are shown from.
 */
public record Environment(Map<String, String> variables, Path cwd) {
  /** The variable {@code name}, when it's set and not blank: a blank one counts as unset. */
  public Optional<String> get(String name) {
    return Optional.ofNullable(variables.get(name)).filter(value -> !value.isBlank());
  }
}
