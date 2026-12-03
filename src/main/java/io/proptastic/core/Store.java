package io.proptastic.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Counterexamples saved under the build directory, one file per property: the counterexample's id,
 * the seed that found it and the shrunk choice sequence, each choice as its value and its bound.
 * The next run replays the choices first, then deletes the file once the property passes on them.
 *
 * <pre>
 * id=c4f1a2b9
 * seed=0
 * choices=1/1 0/4294967295 1/1 0/4294967295 0/1
 * </pre>
 */
public final class Store {
  private final Path dir;

  public Store(Path dir) {
    this.dir = dir.resolve("counterexamples");
  }

  /** A saved counterexample: its seed, and the choices to replay. */
  public record Saved(long seed, TypedChoices choices, Path file) {}

  /**
   * A counterexample's id, {@code c} for counterexample and 8 hex digits: the first 8 of the
   * SHA-256 of the property's id, a newline, and the choices as the file writes them, so the same
   * counterexample has the same id on every machine (decision 52).
   */
  public static String id(String property, TypedChoices choices) {
    try {
      var hash =
          MessageDigest.getInstance("SHA-256")
              .digest((property + "\n" + choices.text()).getBytes(StandardCharsets.UTF_8));
      return "c" + HexFormat.of().formatHex(hash, 0, 4);
    } catch (NoSuchAlgorithmException e) {
      // every JVM has SHA-256: the Java SE specification requires it
      throw new IllegalStateException(e);
    }
  }

  public Path file(String property) {
    return dir.resolve(property.replaceAll("[^A-Za-z0-9._-]", "_") + ".txt");
  }

  public Optional<Saved> load(String property) {
    var file = file(property);
    if (!Files.exists(file)) {
      return Optional.empty();
    }
    try {
      long seed = 0;
      var typed = TypedChoices.empty();
      for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        if (line.startsWith("seed=")) {
          seed = Long.parseLong(line.substring(5).strip());
        } else if (line.startsWith("choices=")) {
          typed = TypedChoices.parse(line.substring(8));
        }
      }
      return Optional.of(new Saved(seed, typed, file));
    } catch (IOException | RuntimeException e) {
      return Optional.empty();
    }
  }

  public Path save(String property, long seed, TypedChoices choices) {
    var file = file(property);
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(
          file,
          "id=%s%nseed=%d%nchoices=%s%n".formatted(id(property, choices), seed, choices.text()),
          StandardCharsets.UTF_8);
      return file;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public void delete(String property) {
    try {
      Files.deleteIfExists(file(property));
    } catch (IOException e) {
      // a stale entry replays once more next time
    }
  }
}
