package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Named alphabets for {@code from(…)}, {@code nonBlank()} and {@code singleLine()} (decision 96):
 * built so, never filtered, so no try is discarded and a counterexample shrinks to {@code a}.
 */
class AlphabetsTest {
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

  private static List<String> drawn(Domain<String> domain, long seed) {
    var drawn = new ArrayList<String>();
    forAll(domain)
        .tries(3_000)
        .seed(seed)
        .allow("nondeterministic", "counts its checks")
        .check(drawn::add);
    return drawn;
  }

  private static String failure(Domain<String> domain, Predicate<String> fails) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .tries(3_000)
                    .seed(0x5eedL)
                    .check(text -> {
                      if (fails.test(text)) {
                        throw new AssertionError("fails on " + text);
                      }
                    }))
        .input();
  }

  private static boolean whitespace(int point) {
    return Arrays.stream(StringDomain.WHITESPACE).anyMatch(each -> each == point);
  }

  private static boolean lineBreak(int point) {
    return Arrays.stream(StringDomain.LINE_BREAKS).anyMatch(each -> each == point);
  }

  @Test
  void fromTakesSeveralAlphabetsOneAfterAnother() {
    var codes = drawn(strings().from(UPPERCASE, DIGITS).ofLength(atLeast(1), atMost(4)), 1);
    assertThat(codes).allMatch(code -> code.chars().allMatch(Character::isLetterOrDigit));
    assertThat(String.join("", codes)).contains("A", "Z", "0", "9");
    assertThat(failure(strings().from(LOWERCASE).nonEmpty(), text -> true))
        .isEqualTo("text = \"a\"");
    assertThat(failure(strings().from(DIGITS, LETTERS).nonEmpty(), text -> true))
        .isEqualTo("text = \"0\"");
  }

  @Test
  void eachAlphabetIsAsciiAndPrintableAsciiIsStringsOwnOrder() {
    for (var alphabet :
        List.of(DIGITS, HEX_DIGITS, LOWERCASE, UPPERCASE, LETTERS, ALPHANUMERIC, WHITESPACE)) {
      assertThat(alphabet.chars()).allMatch(point -> point < 128);
      assertThat(alphabet.chars().distinct().count()).isEqualTo(alphabet.length());
    }
    assertThat(PRINTABLE_ASCII).hasSize(95).startsWith(ALPHANUMERIC).contains(" ", "~");
    assertThat(WHITESPACE.chars()).allMatch(AlphabetsTest::whitespace);
  }

  @Test
  void nonBlankNeverDrawsABlankStringAndDiscardsNothing() {
    for (long seed = 1; seed <= 20; seed++) {
      var texts = drawn(strings().nonBlank(), seed);
      assertThat(texts).hasSize(3_000).noneMatch(String::isBlank);
      assertThat(texts).noneMatch(text -> text.codePoints().allMatch(AlphabetsTest::whitespace));
      assertThat(texts).anyMatch(text -> text.codePoints().anyMatch(AlphabetsTest::whitespace));
    }
    var spaced = drawn(strings().from(WHITESPACE, "x").nonBlank().ofLength(3), 1);
    assertThat(spaced).allMatch(text -> text.contains("x")).contains("x  ", "  x");
  }

  @Test
  void nonBlankShrinksToA() {
    assertThat(failure(strings().nonBlank(), text -> true)).isEqualTo("text = \"a\"");
    assertThat(failure(strings().from(WHITESPACE, DIGITS).nonBlank(), text -> true))
        .isEqualTo("text = \"0\"");
    assertThat(failure(strings().nonBlank(), text -> text.length() > 2))
        .isEqualTo("text = \"aaa\"");
  }

  @Test
  void singleLineNeverDrawsALineBreakAndKeepsTheOtherAwkwardCharacters() {
    var texts = drawn(strings().singleLine(), 1);
    assertThat(texts).noneMatch(text -> text.codePoints().anyMatch(AlphabetsTest::lineBreak));
    var all = String.join("", texts);
    assertThat(all).contains("\t", Character.toString(0x202E), "\\");
    assertThat(drawn(strings().from(WHITESPACE).singleLine(), 1))
        .allMatch(text -> text.chars().allMatch(point -> point == ' ' || point == '\t'));
  }

  @Test
  void bothWordsTogether() {
    var texts = drawn(strings().nonBlank().singleLine(), 1);
    assertThat(texts).noneMatch(String::isBlank);
    assertThat(texts).noneMatch(text -> text.codePoints().anyMatch(AlphabetsTest::lineBreak));
  }

  @Test
  void stringsAloneDrawAsTheyAlwaysHave() {
    var plain = strings();
    assertThat(plain.shape()).isEqualTo("strings[0,100]");
    assertThat(strings().nonBlank().shape()).isEqualTo("strings[1,100].nonBlank");
    assertThat(strings().singleLine().shape()).isEqualTo("strings[0,100].singleLine");
  }

  @Test
  void aWordThatLeavesNothingIsRefused() {
    assertThatThrownBy(() -> strings().ofLength(0).nonBlank())
        .hasMessageContaining("nonBlank() needs room for a character");
    assertThatThrownBy(() -> strings().from(WHITESPACE).nonBlank())
        .hasMessageContaining("isn't whitespace");
    assertThatThrownBy(() -> strings().from("\n\r").singleLine())
        .hasMessageContaining("singleLine() leaves no characters");
    assertThatThrownBy(() -> strings().nonBlank().matching("a+"))
        .hasMessageContaining("matching()");
  }

  @Test
  void aNonBlankStringWithALetterInItIsDrawnAsItsChoicesSay() {
    var letters = strings().from("ab").nonBlank().ofLength(2);
    var replayed = new Source(Choices.replay(TypedChoices.untyped(1, 1)));
    assertThat(replayed.draw(letters)).isEqualTo("bb");
  }
}
