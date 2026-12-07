package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The edges the edge survey added to strings (decisions 143, 144, 147, 152, 155, 156, 159 and 163):
 * each only where the random draw lands, so a replay reads plain characters.
 */
class StringEdgesTest {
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

  /** {@code count} strings drawn at random, each with the choices that drew it. */
  private record Drawn(String text, TypedChoices choices) {}

  private static List<Drawn> drawn(Domain<String> domain, int count) {
    var random = new SplittableRandom(7);
    var out = new ArrayList<Drawn>();
    for (int at = 0; at < count; at++) {
      var choices = Choices.random(random.split());
      var text = new Source(choices).draw(domain);
      out.add(new Drawn(text, choices.drawn()));
    }
    return out;
  }

  private static List<String> texts(Domain<String> domain, int count) {
    return drawn(domain, count).stream().map(Drawn::text).toList();
  }

  private static String failure(Domain<String> domain, Predicate<String> fails) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .tries(3_000)
                    .seed(0x5eedL)
                    .check(
                        text -> {
                          if (fails.test(text)) {
                            throw new AssertionError("fails on " + text);
                          }
                        }))
        .input();
  }

  @Test
  void theNewEdgesComeAfterTheFiftyInTheContractsOrder() {
    assertThat(StringDomain.EDGES).hasSize(95);
    assertThat(StringDomain.EDGES[49]).isEqualTo(0x0627);
    assertThat(Arrays.copyOfRange(StringDomain.EDGES, 50, 95))
        .containsExactly(
            0xDF, 0x130, 0x131, 0x3A3, 0x3C2, 0x212A, 0x17F, 0xFB01, 0x1C5, '$', '{', '}', '(', ')',
            '[', ']', '.', '*', '+', '?', '^', '`', 0x660, 0x661, 0x662, 0x663, 0x664, 0x665, 0x666,
            0x667, 0x668, 0x669, 0x966, 0xFF10, 0xFF11, 0xB2, '=', '-', '@', 0xFF1D, 0x1D2E, 0xFF21,
            0x210C, 0x430, 0x391);
    assertThat(StringDomain.EDGES).doesNotHaveDuplicates();
  }

  @Test
  void eachNewEdgeCharacterIsDrawnAndIsOneChoice() {
    var characters = String.join("", texts(strings(), 20_000));
    for (int edge : Arrays.copyOfRange(StringDomain.EDGES, 50, 95)) {
      assertThat(characters).as("U+%04X", edge).contains(Character.toString(edge));
      assertThat(StringDomain.pointAt(StringDomain.choiceOf(edge))).isEqualTo(edge);
    }
    // a drawn char takes those in the Basic Multilingual Plane too
    var random = new SplittableRandom(3);
    var chars = new StringBuilder();
    for (int at = 0; at < 20_000; at++) {
      chars.append(new Source(Choices.random(random.split())).draw(any(char.class)));
    }
    assertThat(chars.toString()).contains("ß", "K", "١", "＝", "ᴮ", "а");
  }

  @Test
  void aClusterIsDrawnWholeAsPlainCharactersWhereThereIsRoom() {
    var drawn = drawn(strings(), 20_000);
    for (int[] cluster : StringDomain.CLUSTERS) {
      var text = new String(cluster, 0, cluster.length);
      var with = drawn.stream().filter(each -> each.text().contains(text)).findFirst();
      assertThat(with).as(text).isPresent();
      // its choices replay it with no lean at all: plain characters, as any are
      var replayed = new Source(Choices.replay(with.orElseThrow().choices())).draw(strings());
      assertThat(replayed).isEqualTo(with.orElseThrow().text());
    }
    // a string with no room for the family draws an edge character in its place
    assertThat(texts(strings().ofLength(atMost(4)), 20_000))
        .noneMatch(text -> text.contains("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"));
    assertThat(texts(strings().ofLength(atLeast(3), atMost(3)), 20_000))
        .allMatch(text -> text.codePointCount(0, text.length()) == 3)
        .anyMatch(text -> text.equals("1\uFE0F\u20E3"));
  }

  @Test
  void aStringLeansToWholeStringsWhoseHashBreaksCode() {
    assertThat("polygenelubricants".hashCode()).isEqualTo(Integer.MIN_VALUE);
    assertThat("f5a5a608".hashCode()).isZero();
    assertThat("Aa".hashCode()).isEqualTo("BB".hashCode());
    var drawn = texts(strings(), 20_000);
    assertThat(drawn).contains(StringDomain.HASHES);
    // only where its length bounds hold it whole
    assertThat(texts(strings().ofLength(atLeast(3)), 20_000)).doesNotContain("Aa", "BB");
    assertThat(texts(strings().ofLength(atMost(10)), 20_000))
        .doesNotContain("polygenelubricants")
        .contains("f5a5a608");
    // and never from an alphabet of your own
    assertThat(texts(strings().from(LOWERCASE), 20_000)).doesNotContain("polygenelubricants");
  }

  @Test
  void aStringsFirstCharacterLeansToAFormulaTrigger() {
    var drawn = texts(strings().ofLength(atLeast(2)), 40_000);
    for (int trigger : StringDomain.TRIGGERS) {
      var character = Character.toString(trigger);
      long first = drawn.stream().filter(text -> text.startsWith(character)).count();
      long second = drawn.stream().filter(text -> text.substring(1).startsWith(character)).count();
      assertThat(first).as("U+%04X first", trigger).isGreaterThan(second * 2);
    }
  }

  @Test
  void loneSurrogatesAreDrawnOnlyWhenAsked() {
    Predicate<String> lone =
        text -> text.chars().anyMatch(unit -> Character.isSurrogate((char) unit)) && !paired(text);
    assertThat(texts(strings(), 20_000)).noneMatch(lone);
    var drawn = texts(strings().loneSurrogates(), 20_000);
    var units = String.join("", drawn);
    for (int edge : StringDomain.SURROGATE_EDGES) {
      assertThat(units).as("U+%04X", edge).contains(Character.toString((char) edge));
    }
    assertThat(drawn).anyMatch(lone);
    // the surrogates come last in strings' order, after U+10FFFF
    var one = strings().loneSurrogates().ofLength(1);
    assertThat(DomainsTest.at(one, StringDomain.CODE_POINTS)).isEqualTo("\uD800");
    assertThat(DomainsTest.at(one, StringDomain.CODE_POINTS + 0x7FFL)).isEqualTo("\uDFFF");
    assertThat(DomainsTest.at(one, StringDomain.CODE_POINTS - 1L)).isEqualTo("\uDBFF\uDFFF");
    assertThat(DomainsTest.at(strings().ofLength(1), StringDomain.CODE_POINTS))
        .isNotEqualTo("\uD800");
    assertThat(strings().loneSurrogates().shape()).endsWith(".loneSurrogates");
  }

  private static boolean paired(String text) {
    return text.codePoints().noneMatch(point -> point >= 0xD800 && point <= 0xDFFF);
  }

  @Test
  void aLoneSurrogateShrinksAsAnyCharacterAndPrintsEscaped() {
    var input =
        failure(
            strings().loneSurrogates(),
            text -> text.codePoints().anyMatch(point -> point >= 0xD800 && point <= 0xDFFF));
    assertThat(input).isEqualTo("text = \"\\ud800\"");
  }
}
