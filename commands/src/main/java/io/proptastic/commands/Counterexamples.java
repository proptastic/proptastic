package io.proptastic.commands;

import io.proptastic.core.FileName;
import io.proptastic.core.Store;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The counterexamples, {@code counterexamples/<name>.txt} in proptastic's directory: the one a
 * property's last run saved, replayed first next time. The file holds its id, the seed, signed as
 * Java's {@code long} prints it, and the choices. A file with an {@code id=} that isn't one,
 * choices that break their grammar or a {@code format=} line is refused, and counts as none saved
 * (decision 67).
 */
final class Counterexamples {
  private Counterexamples() {}

  static final String DIR = "counterexamples";

  private static final Pattern ID = Pattern.compile("c[0-9a-f]{8}");
  private static final Pattern SEED = Pattern.compile("-?[0-9]+");

  /**
   * A saved counterexample.
   *
   * @param id its id as the file holds it; none in a file from before ids
   * @param seed the seed of the run that found it
   */
  record Saved(Path file, Optional<String> id, long seed, Choices choices) {
    /** Its id: the one the file holds, else decision 52's for {@code property}, the exact id. */
    String idFor(String property) {
      return id.orElseGet(() -> Store.hash(property, choices.text()));
    }

    /** The seed as a failure prints it: {@code 0x} and hex digits. */
    String seedText() {
      return "0x" + Long.toHexString(seed);
    }
  }

  /** A file it refused, and why, for a warning that names it. */
  record Refused(Path file, String problem) {
    @Override
    public String toString() {
      return file + ": " + problem;
    }
  }

  /** What {@link #readAll} found: the counterexamples read, and the files it refused. */
  record Found(List<Saved> saved, List<Refused> refused) {}

  static Path file(Path dir, String property) {
    return dir.resolve(DIR).resolve(FileName.of(property) + ".txt");
  }

  /** The counterexample saved for the property whose exact id is {@code property}. */
  static Optional<Saved> read(Path dir, String property) {
    var file = file(dir, property);
    try {
      return Optional.of(parse(text(file), file));
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException | IllegalArgumentException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
  }

  /**
   * Every counterexample saved in proptastic's {@code dir}, in order of their files' names. A file
   * it can't read or refuses is kept in {@link Found#refused}: one file never hides the rest.
   */
  static Found readAll(Path dir) {
    var saved = new ArrayList<Saved>();
    var refused = new ArrayList<Refused>();
    for (var file : Listing.files(dir.resolve(DIR), ".txt")) {
      try {
        saved.add(parse(text(file), file));
      } catch (IOException | IllegalArgumentException e) {
        refused.add(new Refused(file, String.valueOf(e.getMessage())));
      }
    }
    return new Found(List.copyOf(saved), List.copyOf(refused));
  }

  /** A file's text, refused when it isn't UTF-8, as the CLI refuses it. */
  private static String text(Path file) throws IOException {
    try {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(Files.readAllBytes(file)))
          .toString();
    } catch (CharacterCodingException e) {
      throw new IOException("stream did not contain valid UTF-8", e);
    }
  }

  /**
   * A counterexample file's text; throws {@link IllegalArgumentException} saying why it's refused.
   * A line it doesn't know is skipped.
   */
  static Saved parse(String text, Path file) {
    Optional<String> id = Optional.empty();
    Optional<Long> seed = Optional.empty();
    Optional<Choices> choices = Optional.empty();
    for (var line : text.split("\n", -1)) {
      line = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
      if (line.startsWith("id=")) {
        id = Optional.of(id(line.substring(3)));
      } else if (line.startsWith("seed=")) {
        seed = Optional.of(seed(line.substring(5)));
      } else if (line.startsWith("choices=")) {
        choices = Optional.of(Choices.parse(line.substring(8)));
      } else if (line.startsWith("format=")) {
        throw new IllegalArgumentException(
            "`" + line + "` is a later form of a counterexample's file than this proptastic reads");
      }
    }
    if (seed.isEmpty() || choices.isEmpty()) {
      throw new IllegalArgumentException(
          "isn't a counterexample: it needs a seed= and a choices= line");
    }
    return new Saved(file, id, seed.get(), choices.get());
  }

  private static String id(String said) {
    if (!ID.matcher(said).matches()) {
      throw new IllegalArgumentException(
          "`id=" + said + "` isn't a counterexample's id, a c and eight lower-case hex digits");
    }
    return said;
  }

  /** A signed decimal, as Java's {@code long} prints it, or an unsigned one: never a {@code +}. */
  private static long seed(String said) {
    if (SEED.matcher(said).matches()) {
      try {
        return said.startsWith("-") ? Long.parseLong(said) : Long.parseUnsignedLong(said);
      } catch (NumberFormatException e) {
        // past 64 bits: said below
      }
    }
    throw new IllegalArgumentException("`seed=" + said + "` isn't a seed, a 64-bit number");
  }
}
