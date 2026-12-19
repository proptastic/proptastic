package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.core.Manifest;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/**
 * Steps on threads keep 100 tries unless they say, as each try runs many schedules: the stateful
 * default, 500 for each step (decision 185), is for steps on one thread.
 */
class StatefulTriesOnThreadsTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
  }

  private static Steps<AtomicLong> aCounter() {
    return steps(AtomicLong::new)
        .step("add", longs().atLeast(1).atMost(9), AtomicLong::addAndGet)
        .step("read", counter -> record(counter.get()));
  }

  private int triesInTheManifest() throws Exception {
    var manifest = JsonMapper.builder().build().readTree(dir.resolve(Manifest.FILE).toFile());
    return manifest.get("properties").get(0).get("tries").asInt();
  }

  @Test
  void stepsOnThreadsKeepAHundred() throws Exception {
    forAll(aCounter()).threads(2).seed(0x5eed).check();
    assertEquals(100, triesInTheManifest());
  }

  @Test
  void triesSaidBeforeTheThreadsCarryOver() throws Exception {
    forAll(aCounter()).tries(7).threads(2).seed(0x5eed).check();
    assertEquals(7, triesInTheManifest());
  }
}
