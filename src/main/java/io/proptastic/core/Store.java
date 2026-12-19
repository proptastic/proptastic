package io.proptastic.core;

import io.proptastic.Internal;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Counterexamples saved under the build directory, one file per property: the counterexample's id,
 * the seed that found it and the shrunk choice sequence, each choice as its value and its bound,
 * then, when it drew a value in a region zone, the tz database's version its rules came from
 * (decision 91). The next run replays the choices first, then deletes the file once the property
 * passes on them. Each line ends with a line feed, on every platform.
 *
 * <pre>
 * id=c4f1a2b9e
 * seed=0
 * choices=1/1 0/4294967295 1/1 0/4294967295 0/1
 * </pre>
 *
 * <p>This is the one place ids are made (decision 67): an id is hashed when a counterexample is
 * first saved, and kept from then on. Whatever saves a counterexample, a run or a fuzz worker,
 * saves it through {@link #save}, which keeps the id of the file it replaces when that file holds
 * the same choices.
 */
@Internal
public final class Store {
  private static final Pattern ID = Pattern.compile("c[0-9a-f]{8}");

  private final Path dir;

  /**
   * The store under {@code dir}, the run's directory: its counterexamples are in {@code
   * counterexamples/}.
   */
  public Store(Path dir) {
    this.dir = dir.resolve("counterexamples");
  }

  /**
   * A saved counterexample: its id, as the file holds it, its seed, the choices to replay, and the
   * tz database's version when it drew a value in a region zone.
   */
  public record Saved(
      String id, long seed, TypedChoices choices, Path file, @Nullable String tzdb) {}

  /**
   * The id a counterexample of {@code property} with these choices has: the one its saved file
   * holds when that file's choices are these, value for value, else a new one ({@link #hash}).
   */
  public String id(String property, TypedChoices choices) {
    return load(property)
        .filter(saved -> Arrays.equals(saved.choices().values(), choices.values()))
        .map(Saved::id)
        .orElseGet(() -> hash(property, choices.text()));
  }

  /**
   * A new counterexample's id, {@code c} for counterexample and 8 hex digits: the first 8 of the
   * SHA-256 of the property's id, a newline, and the choices as the file writes them, so the same
   * counterexample has the same id on every machine (decision 52). Only for a counterexample not
   * yet saved: once saved, its id is what its file says ({@link #id}).
   */
  public static String hash(String property, String choices) {
    try {
      var hash =
          MessageDigest.getInstance("SHA-256")
              .digest((property + "\n" + choices).getBytes(StandardCharsets.UTF_8));
      return "c" + HexFormat.of().formatHex(hash, 0, 4);
    } catch (NoSuchAlgorithmException e) {
      // every JVM has SHA-256: the Java SE specification requires it
      throw new IllegalStateException(e);
    }
  }

  /**
   * The file a counterexample of the property whose exact id is {@code property} is saved in: its
   * {@link FileName}, safe on every system and no other property's, and {@code .txt}.
   */
  public Path file(String property) {
    return dir.resolve(FileName.of(property) + ".txt");
  }

  /**
   * The counterexample saved for {@code property}, its id as the file says. A file written before
   * ids, with no {@code id=}, gets the hash of its {@code choices=} line as written; one whose id
   * isn't an id, or with a {@code format=} line, a form this reader doesn't know, isn't read.
   */
  public Optional<Saved> load(String property) {
    var file = file(property);
    if (!Files.exists(file)) {
      return Optional.empty();
    }
    try {
      var read = new Read();
      Files.readAllLines(file, StandardCharsets.UTF_8).forEach(read::line);
      return read.saved(property, file);
    } catch (IOException | RuntimeException e) {
      return Optional.empty();
    }
  }

  /** A counterexample file's lines, as they're read. */
  private static final class Read {
    private @Nullable String id;
    private long seed;
    private String choices = "";
    private @Nullable String tzdb;
    private boolean foreign;

    void line(String line) {
      if (line.startsWith("id=")) {
        id = line.substring(3);
      } else if (line.startsWith("seed=")) {
        seed = Long.parseLong(line.substring(5));
      } else if (line.startsWith("choices=")) {
        choices = line.substring(8);
      } else if (line.startsWith("tzdb=")) {
        tzdb = line.substring(5);
      } else if (line.startsWith("format=")) {
        foreign = true;
      }
    }

    Optional<Saved> saved(String property, Path file) {
      var typed = TypedChoices.parse(choices);
      var said = id != null ? id : hash(property, choices);
      if (foreign || !ID.matcher(said).matches()) {
        return Optional.empty();
      }
      return Optional.of(new Saved(said, seed, typed, file, tzdb));
    }
  }

  /**
   * Saves a counterexample of {@code property}, over any saved before: with the id that one had
   * when it holds the same choices, as when a replay finds it again, else a new one.
   */
  public Saved save(String property, long seed, TypedChoices choices) {
    return save(property, seed, choices, null);
  }

  /**
   * As {@link #save(String, long, TypedChoices)}, with {@code tzdb=} when {@code tzdb}, the tz
   * database's version, is given: the counterexample drew a value in a region zone.
   */
  public Saved save(String property, long seed, TypedChoices choices, @Nullable String tzdb) {
    var file = file(property);
    var id = id(property, choices);
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(
          file,
          "id="
              + id
              + "\nseed="
              + seed
              + "\nchoices="
              + choices.text()
              + "\n"
              + (tzdb == null ? "" : "tzdb=" + tzdb + "\n"),
          StandardCharsets.UTF_8);
      return new Saved(id, seed, choices, file, tzdb);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Deletes the counterexample saved for {@code property}, if there is one. */
  public void delete(String property) {
    try {
      Files.deleteIfExists(file(property));
    } catch (IOException e) {
      // a stale entry replays once more next time
    }
  }
}
