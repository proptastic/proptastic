package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code orderLaws} and {@code equalityLaws} (decisions 150 and 151). */
class LawsTest {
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

  private static PropertyFailure failure(Laws<?> laws) {
    return assertThrows(PropertyFailure.class, () -> laws.seed(0x5eedL).check());
  }

  /** What {@code running} printed on stderr. */
  private static String stderr(Runnable running) {
    var was = System.err;
    var out = new ByteArrayOutputStream();
    System.setErr(new PrintStream(out, true, StandardCharsets.UTF_8));
    try {
      running.run();
    } finally {
      System.setErr(was);
    }
    return out.toString(StandardCharsets.UTF_8);
  }

  @Test
  void aTotalOrderPasses() {
    orderLaws(integers(), Comparator.naturalOrder()).seed(0x5eedL).check();
    orderLaws(strings(), Comparator.naturalOrder()).seed(0x5eedL).check();
    orderLaws(doubles(), Double::compare).seed(0x5eedL).check();
  }

  @Test
  void aComparatorThatIgnoresNaNFailsAntisymmetricOrTransitive() {
    Comparator<Double> naive = (one, other) -> one < other ? -1 : one > other ? 1 : 0;
    var failed = failure(orderLaws(doubles(), naive).tries(1_000));
    assertThat(failed.getMessage()).containsAnyOf("transitive:", "antisymmetric:");
    assertThat(failed.input()).contains("NaN").contains("a = ").contains("b = ").contains("c = ");
  }

  @Test
  void eachOrderLawIsNamed() {
    Comparator<Integer> after = (one, other) -> one.equals(other) ? 1 : Integer.compare(one, other);
    assertThat(failure(orderLaws(integers(), after)).getMessage()).contains("reflexive:");
    Comparator<Integer> lopsided = (one, other) -> one.equals(other) ? 0 : one < other ? -1 : 0;
    assertThat(failure(orderLaws(integers(), lopsided)).getMessage()).contains("antisymmetric:");
    // level with all but a neighbour: close values tie, so 0 ~ 1 ~ 2 but 0 < 2
    Comparator<Integer> near =
        (one, other) -> Math.abs((long) one - other) <= 1 ? 0 : Integer.compare(one, other);
    assertThat(failure(orderLaws(integers().atLeast(0).atMost(3), near)).getMessage())
        .contains("transitive:");
  }

  @Test
  void anOrderInconsistentWithEqualsOnlyWarnsOnce() {
    var scales = elements(new BigDecimal("1.0"), new BigDecimal("1.00"));
    var printed = stderr(() -> orderLaws(scales, BigDecimal::compareTo).seed(0x5eedL).check());
    assertThat(printed).contains("! consistent with equals: compare(");
    assertThat(printed.lines().filter(line -> line.startsWith("! consistent"))).hasSize(1);
  }

  @Test
  void bAndCAreDrawnAgainOneTryInFourAsSeparateValues() {
    var drawA = new Again<>(lists(integers()), null);
    var drawB = new Again<>(lists(integers()), drawA);
    var drawC = new Again<>(lists(integers()), drawB);
    var random = new SplittableRandom(9);
    int someB = 0;
    int sameB = 0;
    int someC = 0;
    int sameC = 0;
    for (int at = 0; at < 4_000; at++) {
      var source = new Source(Choices.random(random.split()));
      var first = source.draw(drawA);
      var second = source.draw(drawB);
      var third = source.draw(drawC);
      // a list of one or more, which two separate draws seldom give again
      if (!first.isEmpty()) {
        someB++;
        if (first.equals(second)) {
          assertThat(second).isNotSameAs(first);
          sameB++;
        }
      }
      if (!second.isEmpty()) {
        someC++;
        if (second.equals(third)) {
          assertThat(third).isNotSameAs(second);
          sameC++;
        }
      }
    }
    assertThat((double) sameB / someB).isCloseTo(0.25, within(0.03));
    assertThat((double) sameC / someC).isCloseTo(0.25, within(0.03));
  }

  @Test
  void anExampleIsTheThreeValues() {
    var failed =
        failure(
            equalityLaws(integers().map(Near::new)).example(new Near(0), new Near(1), new Near(2)));
    assertThat(failed.input()).contains("a = ", "b = ", "c = ");
    assertThat(failed.getMessage()).contains("transitive:");
  }

  /** The failure's message on the one example {@code a}, {@code b}, {@code c}. */
  private static <T> String broken(Comparator<T> order, T a, T b, T c) {
    var example = orderLaws(integers().map(number -> a), order).example(a, b, c).tries(0);
    return assertThrows(PropertyFailure.class, example::check).getMessage();
  }

  /** Rock, paper, scissors on 0, 1 and 2: each beats the next, so no order. */
  private static final Comparator<Integer> CYCLE =
      (one, other) -> one.equals(other) ? 0 : Math.floorMod(other - one, 3) == 1 ? -1 : 1;

  @Test
  void eachOrderLawSaysWhatBrokeIt() {
    Comparator<Integer> after = (one, other) -> one.equals(other) ? 1 : Integer.compare(one, other);
    assertThat(broken(after, 1, 2, 3)).contains("reflexive: compare(a, a) is 1, not 0");
    Comparator<Integer> lopsided = (one, other) -> one.equals(other) ? 0 : one < other ? -1 : 0;
    assertThat(broken(lopsided, 1, 2, 3))
        .contains("antisymmetric: compare(a, b) is -1 and compare(b, a) is 0");
    assertThat(broken(lopsided, 2, 2, 3))
        .contains("antisymmetric: compare(b, c) is -1 and compare(c, b) is 0");
    assertThat(broken(CYCLE, 0, 1, 2))
        .contains(
            "transitive: compare(a, b) is negative and compare(b, c) is negative, but compare(a,"
                + " c) is positive");
    assertThat(broken(CYCLE, 2, 1, 0))
        .contains(
            "transitive: compare(a, b) is positive and compare(b, c) is positive, but compare(a,"
                + " c) is negative");
    Comparator<Integer> near =
        (one, other) -> Math.abs(one - other) <= 1 ? 0 : Integer.compare(one, other);
    assertThat(broken(near, 0, 1, 2))
        .contains(
            "transitive: compare(a, b) is 0, but compare(a, c) is negative and compare(b, c) is 0");
    assertThat(broken(near, 2, 1, 0))
        .contains(
            "transitive: compare(a, b) is 0, but compare(a, c) is positive and compare(b, c) is 0");
  }

  @Test
  void aTotalOrderOfEachShapePasses() {
    // each way round, and level, for each pair: none fails the laws
    for (var triple :
        List.of(List.of(0, 1, 2), List.of(2, 1, 0), List.of(1, 1, 1), List.of(0, 2, 1))) {
      orderLaws(integers(), Comparator.<Integer>naturalOrder())
          .example(triple.get(0), triple.get(1), triple.get(2))
          .tries(0)
          .check();
    }
  }

  @Test
  void theWarningNamesThePairAndWhatASortedSetDoes() {
    var one = new BigDecimal("1.0");
    var two = new BigDecimal("1.00");
    var printed =
        stderr(
            () ->
                orderLaws(elements(one), BigDecimal::compareTo)
                    .example(one, two, one)
                    .tries(0)
                    .check());
    assertThat(printed)
        .isEqualTo(
            "! consistent with equals: compare(a, b) is 0, but a.equals(b) is false, with a = 1.0"
                + " and b = 1.00: a TreeSet or TreeMap ordered so keeps only one of them"
                + System.lineSeparator());
    Comparator<Badly> byNameThenAge =
        Comparator.comparing(Badly::name).thenComparingInt(Badly::age);
    var ada = new Badly("Ada", 1);
    var older = new Badly("Ada", 2);
    var other =
        stderr(
            () ->
                orderLaws(elements(ada), byNameThenAge).example(ada, ada, older).tries(0).check());
    // the record shows by its class's name, which mutastic's copy of this class changes
    assertThat(other)
        .startsWith(
            "! consistent with equals: compare(b, c) is not 0, but b.equals(c) is true, with b =")
        .contains("Badly(\"Ada\", 1) and c = ")
        .endsWith(
            "Badly(\"Ada\", 2): a TreeSet or TreeMap ordered so keeps both as different"
                + System.lineSeparator());
    assertThat(stderr(() -> orderLaws(elements(1, 2), Comparator.<Integer>naturalOrder()).check()))
        .isEmpty();
  }

  @Test
  void aLawsDrawsShapeIsItsDomainsAndAgain() {
    var drawA = new Again<>(integers(), null);
    var drawB = new Again<>(integers(), drawA);
    assertThat(drawA.shape()).isEqualTo(integers().shape());
    assertThat(drawB.shape()).isEqualTo("again(" + integers().shape() + ")");
  }

  @Test
  void aLawsDrawsPlainChoicesAreItsDomainsAfterAnUnsetFlag() {
    var drawA = new Again<>(integers(), null);
    var drawB = new Again<>(integers(), drawA);
    assertThat(drawA.plainChoices(5)).isEqualTo(integers().plainChoices(5));
    assertThat(drawB.plainChoices(5))
        .startsWith(0L)
        .hasSize(integers().plainChoices(5).length + 1)
        .endsWith(integers().plainChoices(5));
    var mapped = integers().map(number -> number);
    assertThat(new Again<>(mapped, null).plainChoices(5)).isNull();
    assertThat(new Again<>(mapped, new Again<>(mapped, null)).plainChoices(5)).isNull();
  }

  /** Throws on {@code null}, as an {@code equals} that casts first does. */
  record Throwing(int n) {
    @Override
    @SuppressWarnings("EqualsGetClass")
    public boolean equals(Object other) {
      return other.getClass() == Throwing.class && ((Throwing) other).n == n;
    }

    @Override
    public int hashCode() {
      return n;
    }
  }

  @Test
  void anEqualsThatThrowsOnNullBreaksTheNullLaw() {
    var failed = failure(equalityLaws(integers().map(Throwing::new)));
    assertThat(failed.getMessage())
        .contains("null: a.equals(null) threw java.lang.NullPointerException");
    assertThat(failed.getCause()).hasCauseInstanceOf(NullPointerException.class);
  }

  /** Equal by name, hashed by name and age. */
  record Badly(String name, int age) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Badly that && that.name.equals(name);
    }

    @Override
    public int hashCode() {
      return name.hashCode() * 31 + age;
    }
  }

  @Test
  void eachEqualityLawIsNamed() {
    equalityLaws(any(Badly.class).map(badly -> badly.name())).seed(0x5eedL).check();
    var ada = integers().atLeast(0).atMost(3).map(age -> new Badly("Ada", age));
    assertThat(failure(equalityLaws(ada)).getMessage()).contains("hash:");
    assertThat(failure(equalityLaws(integers().map(Never::new))).getMessage())
        .contains("reflexive:");
    assertThat(failure(equalityLaws(integers().map(Nullish::new))).getMessage()).contains("null:");
    assertThat(failure(equalityLaws(integers().map(Lopsided::new))).getMessage())
        .contains("symmetric:");
    assertThat(failure(equalityLaws(integers().atLeast(0).atMost(3).map(Near::new))).getMessage())
        .contains("transitive:");
  }

  /** Never equal, even to itself. */
  record Never(int n) {
    @Override
    public boolean equals(Object other) {
      return false;
    }

    @Override
    public int hashCode() {
      return n;
    }
  }

  /** Equal to null, and throws on it. */
  record Nullish(int n) {
    @Override
    @SuppressWarnings("EqualsHashCode")
    public boolean equals(Object other) {
      return other == null || (other instanceof Nullish that && that.n == n);
    }

    @Override
    public int hashCode() {
      return n;
    }
  }

  /** Equal to any lesser or equal one. */
  record Lopsided(int n) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Lopsided that && that.n <= n;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }

  /** Equal to a neighbour. */
  record Near(int n) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Near that && Math.abs((long) that.n - n) <= 1;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }
}
