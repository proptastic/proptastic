package com.example.races;

import static io.proptastic.Proptastic.*;

import io.proptastic.ThreadedProperty;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.junit.jupiter.api.Test;

/**
 * SPIKE: each race as a property on two threads. A test never fails: it writes FOUND with the
 * failure's first lines, or MISSED, and the time, to {@code races.out}, so a run with the agent
 * and one without can be compared, and two runs diffed.
 */
class RacesTest {
  private static void verdict(String race, ThreadedProperty<?> property) throws IOException {
    long started = System.nanoTime();
    String said;
    try {
      property.check();
      said = "MISSED";
    } catch (AssertionError failed) {
      said = "FOUND\n" + failed.getMessage();
    }
    long millis = (System.nanoTime() - started) / 1_000_000;
    var out = Path.of(System.getProperty("races.out", "build/races.txt"));
    Files.createDirectories(out.getParent());
    Files.writeString(
        out,
        "== " + race + " (" + millis + " ms)\n" + said + "\n",
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND);
  }

  @Test
  void lostUpdate() throws IOException {
    verdict(
        "1 lost update",
        forAll(steps(Counter::new).step("increment", Counter::increment)).threads(2).seed(1));
  }

  @Test
  void synchronizedOnly() throws IOException {
    verdict(
        "2 synchronized only",
        forAll(
                steps(SyncAccount::new)
                    .step(
                        "withdraw",
                        longs().atLeast(1).atMost(100),
                        (account, amount) -> record(account.withdraw(amount))))
            .threads(2)
            .seed(1));
  }

  @Test
  void missingLock() throws IOException {
    verdict(
        "3 missing lock",
        forAll(
                steps(Tally::new)
                    .step("add", longs().atLeast(1).atMost(9), Tally::add)
                    .step("addUnlocked", longs().atLeast(1).atMost(9), Tally::addUnlocked))
            .threads(2)
            .seed(1));
  }

  @Test
  void deadlockThroughSynchronized() throws IOException {
    verdict(
        "4 deadlock through synchronized",
        forAll(steps(Transfers::new).step("move", booleans(), Transfers::move))
            .threads(2)
            .seed(1));
  }

  @Test
  void checkThenPut() throws IOException {
    verdict(
        "5 ConcurrentHashMap check then put",
        forAll(
                steps(Registry::new)
                    .step(
                        "register",
                        elements("ada", "alan"),
                        (registry, name) -> record(registry.register(name))))
            .threads(2)
            .seed(1));
  }
}
