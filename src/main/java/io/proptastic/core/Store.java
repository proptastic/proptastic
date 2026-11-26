package io.proptastic.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Failures saved under the build directory, one file per property: the seed that found it and the
 * shrunk choice sequence, each choice as its value and its bound. The next run replays the choices
 * first, then deletes the file once the property passes on them.
 *
 * <pre>
 * seed=0
 * choices=1/1 0/4294967295 1/1 0/4294967295 0/1
 * </pre>
 */
public final class Store {
  private final Path dir;

  public Store(Path dir) {
    this.dir = dir.resolve("failures");
  }

  /** A saved failure: its seed, and the choices to replay. */
  // Never compared or hashed, only carried from where it is made to where it is read: equality by
  // the arrays' identity, which the check warns of, is never asked.
  @SuppressWarnings("ArrayRecordComponent")
  public record Saved(long seed, long[] choices, long[] bounds, Path file) {}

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
      long[] choices = {};
      long[] bounds = {};
      for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        if (line.startsWith("seed=")) {
          seed = Long.parseLong(line.substring(5).strip());
        } else if (line.startsWith("choices=")) {
          var said = line.substring(8).strip();
          var parts = said.isEmpty() ? new String[0] : said.split(" ");
          choices = new long[parts.length];
          bounds = new long[parts.length];
          for (int i = 0; i < parts.length; i++) {
            var typed = parts[i].split("/", 2);
            choices[i] = Long.parseUnsignedLong(typed[0]);
            bounds[i] = typed.length == 2 ? Long.parseUnsignedLong(typed[1]) : -1L;
          }
        }
      }
      return Optional.of(new Saved(seed, choices, bounds, file));
    } catch (IOException | RuntimeException e) {
      return Optional.empty();
    }
  }

  public Path save(String property, long seed, long[] choices, long[] bounds) {
    var file = file(property);
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(
          file,
          "seed=%d%nchoices=%s%n"
              .formatted(
                  seed,
                  java.util.stream.IntStream.range(0, choices.length)
                      .mapToObj(
                          i ->
                              Long.toUnsignedString(choices[i])
                                  + "/"
                                  + Long.toUnsignedString(bounds[i]))
                      .collect(Collectors.joining(" "))));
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
