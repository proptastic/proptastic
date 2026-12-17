package spike;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.core.Shrinker;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class CenturyReachTest {
  private static final Pattern YEAR = Pattern.compile("counterexample: year = (?<year>\\S+)");

  private static boolean isLeapForgetting400(int year) {
    return year % 4 == 0 && year % 100 != 0;
  }

  private static boolean isLeap(int year) {
    return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
  }

  @Test
  void edgeValuesOfYourOwnFindWhatTheRangeMisses() throws Exception {
    System.setProperty("proptastic.replay", "false");
    System.setProperty("proptastic.redraws", "0");
    System.setProperty("proptastic.events", "false");
    var lines = new ArrayList<String>();
    int reached = 0;
    long totalRuns = 0;
    int last = Integer.parseInt(System.getenv().getOrDefault("SPIKE_SEEDS", "300"));
    for (long seed = 1; seed <= last; seed++) {
      System.setProperty("proptastic.shrink", "false");
      var found = run(seed);
      System.setProperty("proptastic.shrink", "true");
      var shrunk = run(seed);
      totalRuns += Shrinker.lastRuns;
      if (shrunk.equals("400")) {
        reached++;
      }
      lines.add(seed + " " + found + " " + shrunk + " runs=" + Shrinker.lastRuns);
    }
    lines.add("reached " + reached + "/" + last + " mean runs " + totalRuns / last);
    Files.write(Path.of(System.getenv().getOrDefault("SPIKE_OUT2", "/tmp/century.txt")), lines);
  }

  private static String run(long seed) {
    try {
      forAll(integers().atLeast(1).atMost(3000))
          .seed(seed)
          .tries(10_000)
          .check(year -> assertEquals(isLeap(year), isLeapForgetting400(year)));
    } catch (Throwable failure) {
      var matcher = YEAR.matcher(String.valueOf(failure.getMessage()));
      return matcher.find() ? matcher.group("year") : "?" + failure.getMessage();
    }
    return "passed";
  }
}
