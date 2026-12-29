package io.proptastic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every draw goes through the typed choice sequence: a domain reads numbers only from its {@link
 * Source}, which records each with its bound, and never from randomness, the clock or the sequence
 * itself. Anything else would draw a value a saved counterexample, a corpus entry or the shrinker
 * can't replay.
 */
class TypedDrawsTest {
  private static final Path DOMAINS = Path.of("src/main/java/io/proptastic");

  /** What a domain mustn't read: the raw sequence, a random source, or the clock. */
  private static final Pattern UNTYPED =
      Pattern.compile(
          "(?<untyped>\\bChoices\\b|\\bRandom\\b|SplittableRandom|ThreadLocalRandom|SecureRandom"
              + "|Math\\.random|nanoTime|currentTimeMillis|Instant\\.now|UUID\\.randomUUID)");

  /**
   * The engine, which seeds the sequence and runs it, or counts through every sequence for {@code
   * .exhaustively()}, walks on through every state for no longer than a second, to explain a
   * failure, its parts and its draws' relations, or to climb toward a {@code target}, to search for
   * fuzz, and the one class domains draw through.
   */
  private static final List<String> ENGINE =
      List.of(
          "Climb.java",
          "Runner.java",
          "Dictionary.java",
          "Exhaustive.java",
          "Explain.java",
          "Fuzz.java",
          "Fuzzing.java",
          "Mutations.java",
          "Parts.java",
          "Relations.java",
          "Source.java",
          "StateGraph.java",
          "Targeting.java",
          "Trial.java");

  @Test
  void domainsDrawOnlyThroughTheirSource() throws IOException {
    List<String> untyped;
    try (Stream<Path> files = Files.list(DOMAINS)) {
      untyped =
          files
              .filter(file -> file.toString().endsWith(".java"))
              .filter(file -> !ENGINE.contains(file.getFileName().toString()))
              .flatMap(TypedDrawsTest::untypedLines)
              .toList();
    }
    assertEquals(List.of(), untyped);
  }

  private static Stream<String> untypedLines(Path file) {
    try {
      var lines = Files.readAllLines(file);
      return lines.stream()
          .filter(line -> !line.strip().startsWith("*") && !line.strip().startsWith("/"))
          .filter(line -> UNTYPED.matcher(line).find())
          .map(line -> file.getFileName() + ": " + line.strip());
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
