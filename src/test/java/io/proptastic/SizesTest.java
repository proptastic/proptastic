package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Statistics;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A run's statistics say how big its sized values came out: the 50th, 90th and 99th percentiles of
 * each sized draw's sizes, and of the sized values inside it (decision 100).
 */
class SizesTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.CORPUS);
    System.clearProperty(Statistics.SETTING);
    System.clearProperty(Events.SETTING);
  }

  @Test
  void aPercentileIsTheLeastSizeWithThatShareAtOrBelow() {
    long[] row = new long[11];
    for (int size = 1; size <= 10; size++) {
      row[size] = 1;
    }
    assertThat(Sizes.at(row, 50)).isEqualTo(5);
    assertThat(Sizes.at(row, 90)).isEqualTo(9);
    assertThat(Sizes.at(row, 99)).isEqualTo(10);
    assertThat(Sizes.at(new long[] {3}, 99)).isZero();
  }

  @Test
  void eachSizedDrawAndTheSizedValuesInsideItHaveARow() {
    var sizes = new Sizes();
    sizes.add(
        List.of(
            new Sizes.Drawn(0, true, Sizes.Kind.LIST, 2),
            new Sizes.Drawn(0, false, Sizes.Kind.STRING, 4),
            new Sizes.Drawn(0, false, Sizes.Kind.STRING, 6),
            new Sizes.Drawn(1, true, Sizes.Kind.STRING, 1)));
    var rows = sizes.rows(place -> List.of("xs", "name").get(place));
    assertThat(rows.keySet()).containsExactly("xs", "strings in xs", "name");
    assertThat(rows.get("strings in xs")).isEqualTo(new Sizes.Percentiles(4, 6, 6));
  }

  @Test
  void aPassPrintsTheSizesWhenAsked() {
    System.setProperty(Statistics.SETTING, "on");
    var out = new ByteArrayOutputStream();
    var console = System.out;
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      forAll(lists(strings()), bytes()).seed(0x5eedL).check((xs, data) -> {});
    } finally {
      System.setOut(console);
    }
    var lines = out.toString(StandardCharsets.UTF_8).lines().toList();
    assertThat(lines.get(0)).isEqualTo("aPassPrintsTheSizesWhenAsked passed 100 tries");
    assertThat(lines.get(1)).isEqualTo("  sizes              p50   p90   p99");
    assertThat(lines.get(2)).matches("  xs +\\d+ +\\d+ +\\d+");
    assertThat(lines.get(3)).matches("  strings in xs +\\d+ +\\d+ +\\d+");
    assertThat(lines.get(4)).matches("  data +\\d+ +\\d+ +\\d+");
  }

  @Test
  void aFailureWithAClassifyTableHasTheSizesUnderIt() throws Exception {
    // a gate can switch events off around the run; this test reads one
    System.setProperty(Events.SETTING, "true");
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(integers()))
                    .seed(0x5eedL)
                    .check(
                        xs -> {
                          classify(xs.isEmpty(), "empty");
                          assertThat(xs).hasSizeLessThan(3);
                        }));
    var report = failed.report();
    assertThat(report).contains("\n\n  classify ").contains("\n\n  sizes ");
    assertThat(report.substring(report.indexOf("  sizes"))).containsPattern("\n  xs +\\d+");
    var event =
        Files.readString(
            Events.file(
                dir,
                SizesTest.class.getName() + "#aFailureWithAClassifyTableHasTheSizesUnderIt()"));
    assertThat(event)
        .containsPattern("\"sizes\":\\{\"xs\":\\{\"p50\":\\d+,\"p90\":\\d+,\"p99\":\\d+}}");
  }

  @Test
  void aFailureWithoutClassifyPrintsNoSizes() {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(integers()))
                    .seed(0x5eedL)
                    .check(xs -> assertThat(xs).hasSizeLessThan(3)));
    assertThat(failed.report()).doesNotContain("sizes");
  }
}
