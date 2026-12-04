package io.proptastic.commands;

import io.proptastic.core.FileName;
import io.proptastic.core.Store;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The counterexamples, {@code counterexamples/<name>.txt} in proptastic's directory: the one a
 * property's last run saved, replayed first next time. A file with an {@code id=} that isn't one,
 * no seed or choices, or a {@code format=} line is refused, and counts as none saved (decision 67).
 */
final class Counterexamples {
  private Counterexamples() {}

  static final String DIR = "counterexamples";

  private static final Pattern ID = Pattern.compile("c[0-9a-f]{8}");
  private static final Pattern SEED = Pattern.compile("-?[0-9]+");

  /** A saved counterexample: its file, its id if it holds one, its seed and its choices. */
  record Saved(Path file, Optional<String> id, long seed, String choices) {
    /** Its id: the one the file holds, else decision 52's for {@code property}. */
    String idFor(String property) {
      return id.orElseGet(() -> Store.hash(property, choices));
    }

    /** The seed as a failure prints it: {@code 0x} and hex digits. */
    String seedText() {
      return "0x" + Long.toHexString(seed);
    }
  }

  static Path file(Path dir, String property) {
    return dir.resolve(DIR).resolve(FileName.of(property) + ".txt");
  }

  /** The counterexample saved for the property {@code property}; none when there's none. */
  static Optional<Saved> read(Path dir, String property) {
    var file = file(dir, property);
    try {
      return parse(Files.readString(file, StandardCharsets.UTF_8), file);
    } catch (IOException e) {
      // none there, or one it can't read, which counts as none saved
      return Optional.empty();
    }
  }

  /** Every counterexample saved in {@code dir} that it can read, in order of their files' names. */
  static List<Saved> readAll(Path dir) {
    var saved = new ArrayList<Saved>();
    for (var file : files(dir.resolve(DIR), ".txt")) {
      try {
        parse(Files.readString(file, StandardCharsets.UTF_8), file).ifPresent(saved::add);
      } catch (IOException e) {
        // a file it can't read counts as none saved, and never hides the rest
      }
    }
    return saved;
  }

  /** A counterexample file's text; none when it's refused. */
  static Optional<Saved> parse(String text, Path file) {
    Optional<String> id = Optional.empty();
    Optional<Long> seed = Optional.empty();
    Optional<String> choices = Optional.empty();
    for (var line : text.split("\r?\n", -1)) {
      if (line.startsWith("format=")) {
        return Optional.empty();
      } else if (line.startsWith("id=")) {
        id = Optional.of(line.substring(3)).filter(said -> ID.matcher(said).matches());
        if (id.isEmpty()) {
          return Optional.empty();
        }
      } else if (line.startsWith("seed=")) {
        seed = seed(line.substring(5));
      } else if (line.startsWith("choices=")) {
        choices = Optional.of(line.substring(8));
      }
    }
    if (seed.isEmpty() || choices.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(new Saved(file, id, seed.get(), choices.get()));
  }

  /** A signed decimal, as Java's {@code long} prints it, or an unsigned one past it. */
  private static Optional<Long> seed(String said) {
    if (!SEED.matcher(said).matches()) {
      return Optional.empty();
    }
    try {
      return Optional.of(
          said.startsWith("-") ? Long.parseLong(said) : Long.parseUnsignedLong(said));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }

  /** The files in {@code dir} ending in {@code extension}, sorted; none when it isn't there. */
  static List<Path> files(Path dir, String extension) {
    if (!Files.isDirectory(dir)) {
      return List.of();
    }
    try (Stream<Path> listed = Files.list(dir)) {
      return listed
          .filter(Files::isRegularFile)
          .filter(path -> path.getFileName().toString().endsWith(extension))
          .sorted()
          .toList();
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't list " + dir + ": " + e.getMessage());
    }
  }
}
