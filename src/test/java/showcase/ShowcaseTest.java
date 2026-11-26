package showcase;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static showcase.Code.*;

import io.proptastic.Domain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import showcase.Bank.Deposit;
import showcase.Bank.Op;
import showcase.Bank.Transfer;
import showcase.Bank.Withdraw;
import showcase.Trade.Side;

/**
 * What proptastic's fluent chain reads like: the six patterns, the report's three, and two
 * failures.
 */
class ShowcaseTest {

  // ---- domains: combined (Java's lead form) and named, side by side

  static Domain<Trade> trades() {
    return domain(symbols(), quantities(), sides(), Trade::new);
  }

  static Domain<Trade> tradesByName() {
    return domain(
        source ->
            new Trade(source.draw(symbols()), source.draw(quantities()), source.draw(sides())));
  }

  static Domain<String> symbols() {
    return elements("AAPL", "MSFT");
  }

  static Domain<Long> quantities() {
    return longs().atLeast(1).atMost(1_000_000);
  }

  static Domain<Side> sides() {
    return any(Side.class);
  }

  static Domain<Op> operations() {
    var account = integers().atLeast(0).atMost(1);
    var amount = longs().atLeast(1).atMost(500);
    return oneOf(
        domain(account, amount, Deposit::new),
        domain(account, amount, Withdraw::new),
        domain(account, account, amount, Transfer::new));
  }

  // ---- the report's three

  @Test
  void tradesRoundTrip() {
    forAll(trades()).check(t -> assertEquals(t, Codec.decode(Codec.encode(t))));
  }

  @Test
  void tradesRoundTripByName() {
    forAll(tradesByName()).check(t -> assertEquals(t, Codec.decode(Codec.encode(t))));
  }

  @Test
  void sortKeepsSize() {
    forAll(lists(integers()))
        .example(List.of(0, 0))
        .check(xs -> assertEquals(xs.size(), sort(xs).size()));
  }

  @Test
  void moneyIsConserved() {
    forAll(lists(operations()).ofSize(atMost(50)))
        .check(
            ops -> {
              var bank = new Bank(100, 100);
              long expected = 200;
              for (var op : ops) {
                if (bank.apply(op)) expected += op.change();
                assertEquals(expected, bank.total());
              }
            });
  }

  // ---- the six patterns

  /** Round trip: unescape undoes escape. */
  @Test
  void escapingRoundTrips() {
    forAll(strings()).example("a|b\\").check(s -> assertEquals(s, Codec.unescape(Codec.escape(s))));
  }

  /** Idempotence: normalizing twice is normalizing once. */
  @Test
  void normalizingTwiceChangesNothing() {
    forAll(strings())
        .example("  Two  Words ")
        .check(s -> assertEquals(normalize(s), normalize(normalize(s))));
  }

  /** Commutativity: the order of a union doesn't matter. */
  @Test
  void unionCommutes() {
    forAll(sets(integers()), sets(integers()))
        .check((a, b) -> assertEquals(union(a, b), union(b, a)));
  }

  /** Conservation: a merge keeps every element of both lists. */
  @Test
  void mergeKeepsEveryElement() {
    forAll(lists(integers()), lists(integers()))
        .check(
            (a, b) -> {
              var all = new ArrayList<>(a);
              all.addAll(b);
              assertEquals(sort(all), merge(sort(a), sort(b)));
            });
  }

  /** Equivalence: insertion sort agrees with the JDK's. */
  @Test
  void sortMatchesTheJdk() {
    forAll(lists(integers()))
        .check(
            xs -> {
              var expected = new ArrayList<>(xs);
              Collections.sort(expected);
              assertEquals(expected, sort(xs));
            });
  }

  /** Metamorphic: adding k to every element adds k to the max. */
  @Test
  void shiftingShiftsTheMax() {
    var small = integers().atLeast(-1000).atMost(1000);
    forAll(lists(small).ofSize(atLeast(1), atMost(20)), small)
        .example(List.of(-1), 1)
        .check(
            (xs, k) -> {
              classify(k < 0, "shifted down");
              assertEquals(max(xs) + k, max(xs.stream().map(x -> x + k).toList()));
            });
  }

  // ---- examples shared with a @ParameterizedTest

  static final List<List<Integer>> sortExamples =
      List.of(List.of(0, 0), List.of(), List.of(3, 1, 2));

  @ParameterizedTest
  @FieldSource("sortExamples")
  void sortKeepsSizeFor(List<Integer> xs) {
    assertEquals(xs.size(), sort(xs).size());
  }

  @Test
  void sortKeepsSizeWithSharedExamples() {
    forAll(lists(integers()))
        .examples(sortExamples)
        .check(xs -> assertEquals(xs.size(), sort(xs).size()));
  }

  // ---- three that fail on purpose: ./gradlew failing

  /** Sorting by way of a set loses duplicates. Shrinks to [0, 0]. */
  @Tag("failing")
  @Test
  void sortBySetKeepsSize() {
    forAll(lists(integers())).check(xs -> assertEquals(xs.size(), sortBySet(xs).size()));
  }

  /** Inserting keeps the value, checked with AssertJ: the insert never puts it first. */
  @Tag("failing")
  @Test
  void insertKeepsTheValue() {
    forAll(lists(integers()), integers())
        .check(
            (xs, x) -> {
              classify(xs.isEmpty(), "empty");
              assertThat(insertSorted(xs, x)).contains(x);
            });
  }

  /** Encoding without escaping splits a symbol that holds a |. */
  @Tag("failing")
  @Test
  void naiveEncodingRoundTrips() {
    forAll(any(Trade.class))
        .tries(1000)
        .check(trade -> assertEquals(trade, Codec.decode(Codec.encodeNaively(trade))));
  }
}
