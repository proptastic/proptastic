package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code numerals()}: plain text is a whole number in decimal, then sometimes a fraction; one try
 * in 8 an edge, each as likely; a failure shrinks toward {@code 0}, and at an edge no plain path
 * draws, toward {@code -} (decision 154).
 */
class NumeralsTest {
  /** Plain text, by a rule of the test's own: a whole number, then any point and 1 to 3 digits. */
  private static final Pattern PLAIN = Pattern.compile("(0|-?[1-9][0-9]*)(\\.[0-9]{1,3})?");

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static List<String> drawn(int tries) {
    var drawn = new ArrayList<String>();
    forAll(numerals()).tries(tries).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  /** The failure {@code holds} gives, shrunk. */
  private static PropertyFailure failure(Predicate<String> holds) {
    return assertThrows(
        PropertyFailure.class,
        () ->
            forAll(numerals())
                .tries(1_000)
                .seed(0x5eedL)
                .check(
                    text -> {
                      if (!holds.test(text)) {
                        throw new AssertionError(text);
                      }
                    }));
  }

  @Test
  void theEdgesAreTheContractsInItsOrder() {
    assertThat(NumeralDomain.EDGES)
        .containsExactly(
            "-",
            "+",
            ".",
            "1.",
            ".5",
            "-0",
            "00",
            "1e5",
            "0x1F",
            "0X80000000",
            "1L",
            "NaN",
            "Infinity",
            " 1 ",
            "1_000",
            "١٢٣",
            "１",
            "²");
  }

  @Test
  void oneTryInEightIsAnEdgeEachAsLikely() {
    var drawn = drawn(16_000);
    var edges = drawn.stream().filter(NumeralDomain.EDGES::contains).toList();
    assertThat((double) edges.size() / drawn.size()).isCloseTo(1.0 / 8, within(0.01));
    for (var edge : NumeralDomain.EDGES) {
      assertThat(edges.stream().filter(edge::equals).count()).as(edge).isBetween(70L, 155L);
    }
  }

  @Test
  void theRestIsAWholeNumberThenAFractionOneTryInFour() {
    var plain = drawn(16_000).stream().filter(text -> !NumeralDomain.EDGES.contains(text)).toList();
    assertThat(plain).allMatch(text -> PLAIN.matcher(text).matches());
    var fractions = plain.stream().filter(text -> text.contains(".")).toList();
    assertThat((double) fractions.size() / plain.size()).isCloseTo(0.25, within(0.02));
    assertThat(fractions)
        .anyMatch(text -> text.matches(".*\\.[0-9]"))
        .anyMatch(text -> text.matches(".*\\.[0-9]{2}"))
        .anyMatch(text -> text.matches(".*\\.[0-9]{3}"));
    assertThat(plain).anyMatch(text -> text.startsWith("-")).anyMatch(text -> text.length() > 10);
  }

  @Test
  void aFailureShrinksTowardZero() {
    assertThat(failure(text -> false).input()).isEqualTo("text = \"0\"");
    // plain text with a point fails: an edge with one passes
    Predicate<String> noFraction = text -> !PLAIN.matcher(text).matches() || !text.contains(".");
    assertThat(failure(noFraction).input()).isEqualTo("text = \"0.0\"");
  }

  @Test
  void anEdgeNoPlainPathDrawsShrinksTowardTheFirst() {
    assertThat(failure(text -> PLAIN.matcher(text).matches()).input()).isEqualTo("text = \"-\"");
    assertThat(failure(text -> !text.startsWith("0x") && !text.startsWith("0X")).input())
        .isEqualTo("text = \"0x1F\"");
  }

  @Test
  void plainTextIsWhatItsPlainChoicesDraw() {
    var domain = new NumeralDomain();
    for (var text : drawn(2_000)) {
      var plain = domain.plainChoices(text);
      if (NumeralDomain.EDGES.contains(text)) {
        assertThat(plain).as(text).isNull();
      } else {
        assertThat(plain).as(text).isNotNull();
        var again = new Source(Choices.replay(TypedChoices.untyped(plain))).draw(domain);
        assertThat(again).isEqualTo(text);
      }
    }
    assertThat(domain.plainChoices("-0")).isNull();
    assertThat(domain.plainChoices("007")).isNull();
    assertThat(domain.plainChoices("99999999999999999999")).isNull();
    assertThat(domain.plainChoices("1.2345")).isNull();
  }

  /** Its shape, which keys its corpus entries, names it: no other domain's entries are its. */
  @Test
  void itsShapeIsItsName() {
    assertThat(numerals().shape()).isEqualTo("numerals");
  }
}
