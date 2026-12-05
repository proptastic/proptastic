package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Strings a regular expression matches: every draw matches it, and a counterexample shrinks
 * plainly.
 */
class MatchingTest {
  private static List<String> drawn(String regex) {
    var drawn = new ArrayList<String>();
    forAll(strings().matching(regex)).tries(500).check(drawn::add);
    return drawn;
  }

  /**
   * The same draws from {@code seed}: a count that's only likely, not certain, holds on every
   * build.
   */
  private static List<String> drawn(String regex, long seed) {
    var drawn = new ArrayList<String>();
    forAll(strings().matching(regex)).tries(500).seed(seed).check(drawn::add);
    return drawn;
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "[A-Z]{3}-\\d{4}",
        "^(cat|dog|bird)s?$",
        "a+b*c?",
        ".*",
        "[^\"\\\\]*",
        "\\w+@\\w+\\.(com|org)",
        "(?:ab|cd){2,4}",
        "(?<year>\\d{4})-(?<month>0[1-9]|1[0-2])",
        "[\\s\\S]{0,3}",
        "\\x41\\u00e9\\x{1F600}\\t\\0101",
        "[a-c-]+",
        "a{2}b{1,}c{0,2}?",
        "[\\D&]{1,2}",
        "\\.\\[\\]\\(\\)",
        "[^a-z]",
        "x|",
        "[]a]",
        "(|a)b",
      })
  void everyDrawMatchesInFull(String regex) {
    var pattern = Pattern.compile(regex);
    assertThat(drawn(regex)).allMatch(each -> pattern.matcher(each).matches());
  }

  @Test
  void aCounterexampleShrinksToTheFirstAlternativeTheFewestRepeatsAndPlainCharacters() {
    assertThat(shrunk("[A-Z]{3}-\\d{4}")).contains("code = \"AAA-0000\"\n");
    assertThat(shrunk("(cat|dog)s?")).contains("code = \"cat\"\n");
    assertThat(shrunk("[a-z]+\\d*")).contains("code = \"a\"\n");
    assertThat(shrunk("[^a]")).contains("code = \"b\"\n");
  }

  private static String shrunk(String regex) {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(strings().matching(regex))
                    .check(
                        code -> {
                          throw new AssertionError("fails for " + code);
                        }));
    return failure.getMessage() + "\n";
  }

  @Test
  void eachAlternativeIsAsLikelyAsAnother() {
    var animals = drawn("cat|dog|bird|fish", 0x5eedL);
    for (var animal : List.of("cat", "dog", "bird", "fish")) {
      assertThat(animals.stream().filter(animal::equals).count()).isBetween(90L, 160L);
    }
  }

  @Test
  void aRepeatWithNoMostIsAboutSevenMore() {
    double average = drawn("a*", 0x5eedL).stream().mapToInt(String::length).average().orElseThrow();
    assertThat(average).isBetween(5.5, 8.5);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "(?=a)a",
        "(?!a)b",
        "(?<=a)b",
        "(a)\\1",
        "\\bword",
        "(?i)abc",
        "\\p{L}",
        "[a-z&&[^b]]",
        "a^b",
        "\\Qa.b\\E",
        "a{2}{3}",
      })
  void whatDoesntDrawACharacterIsRefusedByName(String regex) {
    assertThatThrownBy(() -> strings().matching(regex))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("matching() can't draw ");
  }

  @Test
  void anExpressionJavaCantCompileIsRefusedWithJavasReason() {
    assertThatThrownBy(() -> strings().matching("[a-"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageStartingWith("matching() needs a regular expression: ");
  }

  @Test
  void aStringsBoundsOrAlphabetCantBeMixedWithARegex() {
    assertThatThrownBy(() -> strings().ofLength(atMost(3)).matching("a+"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> strings().from("ab").matching("a+"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
