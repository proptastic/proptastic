package io.proptastic.commands;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A module of the build: its directory, proptastic's directory in its build's output, where the
 * manifest, the events and the counterexamples are, and its path as the build names it, {@code
 * :core} on Gradle, the directory on Maven, empty for the build's root.
 */
public record Module(Path dir, Path files, String path) {
  /** A property the manifests have, and the module whose manifest it's in. */
  public record Known(Module module, Manifest.Property property) {}

  /** The properties this module's manifest has. */
  public List<Known> known() {
    var known = new ArrayList<Known>();
    for (var property : Manifest.read(files)) {
      known.add(new Known(this, property));
    }
    return known;
  }

  /** The corpus root: {@code PROPTASTIC_CORPUS}, from the module's directory, else its default. */
  Path corpus(Environment environment) {
    return dir.resolve(environment.get("PROPTASTIC_CORPUS").orElse(CorpusFiles.DIR));
  }
}
