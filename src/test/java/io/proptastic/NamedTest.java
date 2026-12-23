package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Statistics;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A draw named by {@code .named(…)}: the name shows where a failure names a draw, wins over the one
 * javac kept, and is output only, so it needn't be a Java name (decision 141).
 */
class NamedTest {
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
  }

  private static PropertyFailure failure(Runnable property) {
    return assertThrows(PropertyFailure.class, property::run);
  }

  @Test
  void aLabelWinsOverTheParameterNameWhereverADrawIsNamed() {
    var failed =
        failure(() ->
            forAll(
                    integers().atLeast(0).atMost(1_000).named("amount in cents"),
                    strings().named("note"))
                .seed(0x5eedL)
                .check((cents, note) -> assertThat(cents).isLessThan(100)));
    assertThat(failed.input()).isEqualTo("amount in cents = 100, note = \"\"");
    assertThat(failed.getMessage()).contains("fails for any: note\n").doesNotContain(": cents =");
    assertThat(failed.pin()).contains(".example(/* amount in cents */ 100, /* note */ \"\")");
  }

  @Test
  void aLabelDrawsAsItsDomainDoes() {
    var named =
        failure(() ->
            forAll(integers().atLeast(0).atMost(1_000).named("low"), longs())
                .seed(0x5eedL)
                .check((amount, other) -> assertThat(amount).isLessThan(100)));
    var plain =
        failure(() ->
            forAll(integers().atLeast(0).atMost(1_000), longs())
                .seed(0x5eedL)
                .check((amount, other) -> assertThat(amount).isLessThan(100)));
    assertThat(named.input()).isEqualTo(plain.input().replace("amount = ", "low = "));
  }

  @Test
  void aLabelOnOneDrawLeavesTheOthersTheirOwnNames() {
    var failed =
        failure(() ->
            forAll(integers().atLeast(0).atMost(9), integers().named("divisor"))
                .seed(0x5eedL)
                .check((cents, divisor) -> assertThat(cents).isLessThan(5)));
    assertThat(failed.input()).startsWith("cents = 5, divisor = ");
  }

  @Test
  void excludingKeepsTheLabel() {
    var failed =
        failure(() ->
            forAll(integers().atLeast(0).atMost(9).named("digit").excluding(0), strings())
                .seed(0x5eedL)
                .check((digit, text) -> assertThat(digit).isLessThan(5)));
    assertThat(failed.input()).startsWith("digit = 5, ");
  }

  @Test
  void theSizesTableNamesALabelledDraw() {
    System.setProperty(Statistics.SETTING, "on");
    var out = new ByteArrayOutputStream();
    var console = System.out;
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      forAll(lists(strings()).named("lines")).seed(0x5eedL).check(xs -> {});
    } finally {
      System.setOut(console);
    }
    var lines = out.toString(StandardCharsets.UTF_8).lines().toList();
    assertThat(lines.get(2)).matches("  lines +\\d+ +\\d+ +\\d+");
    assertThat(lines.get(3)).matches("  strings in lines +\\d+ +\\d+ +\\d+");
  }

  @Test
  void aLabelIsShownWithTheCharactersAValueEscapesEscaped() {
    var failed =
        failure(() ->
            forAll(integers().named("a\u202eb"), integers())
                .seed(0x5eedL)
                .check((first, second) -> assertThat(first).isLessThan(0)));
    assertThat(failed.input()).startsWith("a\\u202eb = ");
  }

  @Test
  void aLabelThatWouldBreakTheCommentOrTheLineIsRefused() {
    for (var label :
        new String[] {
          "", "a */ b", "two\nlines", "a\rb", "a\u0085b", "a\u2028b", "a\u2029b", "\\u002a/"
        }) {
      assertThrows(IllegalArgumentException.class, () -> integers().named(label), label);
    }
  }

  /** A name is for people: a corpus entry drawn before it was named still fits the draw after. */
  @Test
  void namingADrawKeepsItsFingerprint() {
    var cents = integers().atLeast(0).atMost(1_000);
    assertEquals(cents.shape(), cents.named("amount in cents").shape());
  }

  @Test
  void theLastLabelSaidIsTheOne() {
    var failed =
        failure(() ->
            forAll(integers().atLeast(0).named("first").named("second"), integers())
                .seed(0x5eedL)
                .check((first, second) -> assertThat(first).isLessThan(0)));
    assertThat(failed.input()).startsWith("second = 0, ");
  }
}
