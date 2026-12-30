package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Json;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A replay token's one input (decision 226) where a pass claims more than its check: it followed a
 * model or a spec, each of whose outcomes came up, or every schedule of its threads passed.
 */
class ReplayTokenFollowsTest {
  @TempDir Path dir;

  @BeforeEach
  void inItsOwnDirectory() {
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.CORPUS);
    System.clearProperty(Settings.REPLAY);
  }

  /** Fails {@code property}, then sets its token to be replayed. */
  private void failThenReplay(Runnable property) throws IOException {
    assertThrows(PropertyFailure.class, property::run);
    try (var files = Files.walk(dir.resolve("events"))) {
      var lines = Files.readAllLines(files.filter(Files::isRegularFile).findFirst().orElseThrow());
      var event = (Map<?, ?>) Json.read(lines.get(lines.size() - 1));
      System.setProperty(Settings.REPLAY, String.valueOf(event.get("token")));
    }
    var report = assertThrows(PropertyFailure.class, property::run).report();
    assertTrue(report.contains(" failed on the replayed input\n"), report);
  }

  private static String printed(Runnable property) {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      property.run();
    } finally {
      System.setOut(was);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  /** The model's other outcome never came up, and that isn't held against one input. */
  @Test
  void aModelsOtherOutcomesArentAskedFor() throws IOException {
    failThenReplay(() -> desk(1));
    assertEquals(
        "aModelsOtherOutcomesArentAskedFor passed on the replayed input\n", printed(() -> desk(0)));
  }

  private static void desk(long slack) {
    forAll(
            longs().atLeast(0).atMost(10),
            longs().atLeast(1).atMost(5),
            longs().atLeast(0).atMost(20))
        .follows(
            ReserveModel.started(), (held, quantity, limit) -> held + quantity <= limit + slack);
  }

  /** A count the steps raise. */
  static final class Counter {
    static final AtomicInteger made = new AtomicInteger();
    long value;

    Counter() {
      made.incrementAndGet();
    }
  }

  /** TLC judges the steps once they ran, so the replay runs again to fail where it says. */
  @Test
  void aSpecTlcChecksJudgesTheReplay() throws IOException {
    var tla = Files.createDirectories(dir.resolve("models/tla"));
    Files.writeString(
        tla.resolve("Count.tla"),
        """
        ---- MODULE Count ----
        EXTENDS Naturals
        VARIABLE x
        Init == x = 0
        Inc == x' = x + 1
        Reset == x' = 0
        Next == Inc \\/ Reset
        ====
        """);
    Files.writeString(tla.resolve("Count.cfg"), "INIT Init\nNEXT Next\n");
    failThenReplay(() -> counted(tla, 2));
    Counter.made.set(0);
    assertEquals(
        "aSpecTlcChecksJudgesTheReplay passed on the replayed input\n",
        printed(() -> counted(tla, 1)));
    assertEquals(1, Counter.made.get(), "judged as followed, so run once");
  }

  private static void counted(Path tla, long by) {
    Spec<Counter> spec =
        spec(
            "Count",
            tla.resolve("Count.dot"),
            counter -> Map.of("x", counter.value),
            counter -> true);
    forAll(
            steps(Counter::new)
                .step("inc", counter -> counter.value += by)
                .step("reset", counter -> counter.value = 0))
        .follows(spec);
  }

  /** The threads' claim is of many runs, so a replay doesn't make it. */
  @Test
  void aThreadedRunsReplayClaimsOnlyItsInput() throws IOException {
    failThenReplay(() -> tickets(2));
    assertEquals(
        "aThreadedRunsReplayClaimsOnlyItsInput passed on the replayed input\n",
        printed(() -> tickets(100)));
  }

  private static void tickets(int most) {
    forAll(
            steps(Counter::new)
                .step("sell", counter -> counter.value++)
                .invariant("not sold out", counter -> counter.value < most))
        .threads(2)
        .check();
  }
}
