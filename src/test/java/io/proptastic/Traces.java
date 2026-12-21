package io.proptastic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What a search tried, step by step, held to the copy beside the tests in {@code
 * src/test/resources/io/proptastic/traces}: a change to what the explain phase or the shrinking
 * that brings draws together tries shows as a change to its trace, to be read before it's taken in.
 * A trace that differs is written under {@code build/traces}, to read and copy over.
 */
final class Traces {
  private Traces() {}

  /** Holds `actual` to the trace named `name`. */
  static void assertTrace(String name, String actual) {
    var file = name + ".txt";
    String expected;
    try (InputStream in = Traces.class.getResourceAsStream("traces/" + file)) {
      expected = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    if (!expected.equals(actual)) {
      var written = Path.of("build", "traces", file);
      try {
        Files.createDirectories(written.getParent());
        Files.writeString(written, actual);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      assertEquals(expected, actual, "the trace " + name + ", as it is now in " + written);
    }
  }
}
