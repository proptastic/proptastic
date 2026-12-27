package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Corpus;
import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code .inEveryState(…)} among a property's settings, its corpus and what it writes. */
class InEveryStateRunTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, dir.resolve("corpus").toString());
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(
            Settings.REPLAY,
            Settings.DIR,
            Settings.CORPUS,
            Settings.BUDGET,
            Settings.SHRINK,
            Events.SETTING)) {
      System.clearProperty(key);
    }
  }

  /** Two switches, each set on or off: four states. */
  private static StatefulProperty<int[]> switches() {
    return switches(cell -> List.of(cell[0], cell[1]));
  }

  private static StatefulProperty<int[]> switches(Function<int[], Object> state) {
    return forAll(
            steps(() -> new int[2])
                .step(
                    "set",
                    integers().atLeast(0).atMost(1),
                    integers().atLeast(0).atMost(1),
                    (cell, at, on) -> cell[at] = on))
        .inEveryState(state);
  }

  @Test
  void aPassSaysSoWhateverElseItsAsked() {
    assertThat(out(switches()::check)).contains(" passed in every state: 4, the furthest 2 steps");
    assertThat(out(switches().tries(0)::check)).contains(" passed in every state: 4,");
    // every run of its steps would be too many
    assertThat(out(switches().exhaustively()::check)).contains(" passed in every state: 4,");
  }

  @Test
  void aCorpusEntryRunsFirstAndIsNoneOfTheSearchs() {
    Corpus.of(dir.resolve("corpus"), "id.states")
        .add(TypedChoices.parse("1/1 0/0 1/1 1/1 0/1"), "set(1, 1)", "0123456789abcdef");
    var ends = new ArrayList<List<Integer>>();
    var property =
        switches(cell -> {
          ends.add(List.of(cell[0], cell[1]));
          return ends.get(ends.size() - 1);
        });
    assertThat(out(property.id("states")::check)).contains(" passed in every state: 4,");
    assertThat(ends).startsWith(List.of(0, 1), List.of(0, 0), List.of(0, 0), List.of(0, 0));
  }

  @Test
  void aBudgetThatRunsOutPassesOnTheStatesSoFar() {
    System.setProperty(Settings.BUDGET, "PT0.000000001S");
    var err = new ByteArrayOutputStream();
    var was = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    try {
      assertThat(out(switches()::check)).doesNotContain("passed in every state");
    } finally {
      System.setErr(was);
    }
    assertThat(err.toString(StandardCharsets.UTF_8))
        .contains(" passed in 1 state so far, before its budget of 0s ran out");
  }

  @Test
  void aPassDrewNothingSoSaysNothingOfHowSure() throws IOException {
    System.setProperty(Events.SETTING, "true");
    switches().check();
    try (var files = Files.list(dir.resolve("events"))) {
      assertThat(files.toList())
          .singleElement()
          .satisfies(file ->
              assertThat(Files.readString(file))
                  .contains("\"property-passed\"")
                  .doesNotContain("howSure"));
    }
  }

  /** Nothing was sampled, so a share just below what's asked for is surely too rare. */
  @Test
  void aRequiredShareIsJudgedExactly() {
    var half =
        forAll(steps(() -> new int[1]).step("set", booleans(), (cell, on) -> cell[0] = on ? 1 : 0))
            .inEveryState(cell -> {
              require(70, cell[0] == 1, "on");
              return cell[0];
            });
    assertThatThrownBy(half::check)
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("too rare");
  }

  /** The try that breaks an invariant is what failed, though no run could go on after it. */
  @Test
  void aFailureIsSaidBeforeALimitIs() {
    System.setProperty(Settings.SHRINK, "false");
    var last =
        steps(() -> new int[1])
            .step(
                "add",
                booleans(),
                (cell, on) -> {
                  if (!on) {
                    cell[0]++;
                  } else if (cell[0] == 49) {
                    cell[0] = 100;
                  }
                })
            .invariant("small", cell -> cell[0] < 100);
    assertThatThrownBy(() -> forAll(last).inEveryState(cell -> cell[0]).check())
        .isInstanceOf(PropertyFailure.class)
        .hasMessageStartingWith("invariant \"small\" broke after step 50: add(true)");
  }

  private static String out(Runnable run) {
    var out = new ByteArrayOutputStream();
    var was = System.out;
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      run.run();
    } finally {
      System.setOut(was);
    }
    return out.toString(StandardCharsets.UTF_8);
  }
}
