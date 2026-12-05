package cheatsheet;

// snippet: cheatsheet-imports
import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
// end snippet
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/cheatsheet.mdx: a property, its domains and what a check can say. */
class CheatsheetTest {
  /** The numbers, smallest first. */
  static List<Integer> sort(List<Integer> numbers) {
    return numbers.stream().sorted().toList();
  }

  /** Sorts through a set, which keeps a repeated number once. */
  static List<Integer> bySet(List<Integer> numbers) {
    return new ArrayList<>(new TreeSet<>(numbers));
  }

  record Trade(String symbol, long quantity) {}

  // snippet: cheatsheet-property
  @Test
  void sortKeepsSize() {
    forAll(lists(integers())) // which inputs
        .check(xs -> assertThat(sort(xs)).hasSameSizeAs(xs));
  }

  // end snippet

  @Test
  void sortKeepsSizeTuned() {
    // snippet: cheatsheet-chain
    forAll(lists(integers()))
        .example(List.of(0, 0)) // runs first, every run
        .tries(1_000) // random tries after the examples
        .seed(0x5eed) // the same tries every run
        .check(xs -> assertThat(sort(xs)).hasSameSizeAs(xs));
    // end snippet
  }

  @Test
  void twoDraws() {
    // snippet: cheatsheet-two-draws
    forAll(integers(), integers()) // two draws, or more
        .example(0, 1) // a value for each
        .check((one, two) -> assertEquals(one + two, two + one));
    // end snippet
  }

  @Test
  void domains() {
    // snippet: cheatsheet-domains
    var counts = longs().atLeast(1).atMost(1_000);
    var prices = doubles().finite().atLeast(0);
    var codes = strings().ofLength(3).from(UPPERCASE);
    var sides = elements("buy", "sell");
    var baskets = lists(counts).ofSize(atLeast(1));
    var tags = sets(codes);
    var stock = maps(codes, counts);
    var notes = optionals(strings());
    var nonZero = integers().excluding(0);
    var evens = integers().map(half -> half * 2);
    var small = integers().filter(number -> number < 100);
    var mixed = oneOf(weighted(3, evens), nonZero);
    var trades = domain(codes, counts, Trade::new);
    var typed = any(Trade.class).with(Trade::quantity, counts);
    var lengths = integers().atLeast(0).atMost(5);
    var sized = lengths.flatMap(size -> lists(sides).ofSize(size));
    // end snippet
    forAll(prices, baskets, tags, stock, notes, small)
        .tries(10)
        .check((price, basket, tag, held, note, under) -> assertThat(basket).isNotEmpty());
    forAll(nonZero, mixed, trades, typed, sized)
        .tries(10)
        .check((number, mix, trade, any, list) -> assertThat(number).isNotZero());
  }

  @Test
  void division() {
    // snippet: cheatsheet-inside
    forAll(integers(), integers())
        .check(
            (num, den) -> {
              assume(den != 0); // not a try: draw again
              classify(num == 0, "zero"); // counted
              require(10, num < 0, "negative"); // or fail
              assertThat(num / den * den + num % den).isEqualTo(num);
            });
    // end snippet
  }

  @Tag("failing")
  // snippet: cheatsheet-failing
  @Test
  void bySetKeepsSize() {
    forAll(lists(integers())) // sorts through a set
        .check(xs -> assertThat(bySet(xs)).hasSize(xs.size()));
  }
  // end snippet
}
