package spike;

import static io.proptastic.Proptastic.dates;
import static io.proptastic.Proptastic.forAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.core.Shrinker;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ReachTest {
  private static final Pattern DAY = Pattern.compile("counterexample: day = (?<day>\\S+)");

  @Test
  void aMonthOnAndBackIsTheSameDay() throws Exception {
    System.setProperty("proptastic.replay", "false");
    System.setProperty("proptastic.redraws", "0");
    System.setProperty("proptastic.events", "false");
    var lines = new ArrayList<String>();
    int reached = 0;
    long totalRuns = 0;
    long totalNanos = 0;
    int last = Integer.parseInt(System.getenv().getOrDefault("SPIKE_SEEDS", "300"));
    for (long seed = Long.parseLong(System.getenv().getOrDefault("SPIKE_FROM", "1"));
        seed <= last;
        seed++) {
      System.setProperty("proptastic.shrink", "false");
      var found = run(seed);
      System.setProperty("proptastic.shrink", "true");
      long started = System.nanoTime();
      var shrunk = run(seed);
      totalNanos += System.nanoTime() - started;
      totalRuns += Shrinker.lastRuns;
      if (shrunk.equals("2001-01-29")) {
        reached++;
      }
      lines.add(
          seed
              + " "
              + found
              + " "
              + shrunk
              + " runs="
              + Shrinker.lastRuns
              + " steps="
              + Shrinker.lastSteps);
    }
    lines.add(
        "reached "
            + reached
            + "/"
            + last
            + " mean runs "
            + totalRuns / last
            + " mean ms "
            + totalNanos / (double) last / 1_000_000.0);
    Files.write(Path.of(System.getenv().getOrDefault("SPIKE_OUT", "/tmp/reach.txt")), lines);
  }

  private static String run(long seed) {
    try {
      forAll(dates())
          .seed(seed)
          .check(day -> {
            var back = day.plusMonths(1).minusMonths(1);
            assertEquals(day, back);
          });
    } catch (Throwable failure) {
      var matcher = DAY.matcher(String.valueOf(failure.getMessage()));
      return matcher.find() ? matcher.group("day") : "?" + failure.getMessage();
    }
    return "passed";
  }
}
