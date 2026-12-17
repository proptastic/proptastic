package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shrinks held to the contract's {@code shrinks.traces} (decision 176): each from the same start as
 * the other editions', through the same candidates in the same order, to the same choices. A trace
 * keeps a hash of its candidates, so a pass that runs one more, or the same in another order,
 * shows.
 */
class ShrinkTracesTest {
  /** A shrink followed: every candidate it ran, and what it came to. */
  private record Trace(List<String> candidates, Shrinker.Result shrunk) {
    /** As the contract writes a trace, less its scenario and start. */
    String summary() {
      return "%d runs, %d steps, %s, %s"
          .formatted(
              candidates.size(),
              shrunk.steps(),
              shrunk.choices().text(),
              HexFormat.of().toHexDigits(hash(String.join(";", candidates))));
    }
  }

  /** FNV-1a, 64 bits. */
  private static long hash(String text) {
    long hash = 0xcbf2_9ce4_8422_2325L;
    for (byte each : text.getBytes(StandardCharsets.UTF_8)) {
      hash = (hash ^ Byte.toUnsignedLong(each)) * 0x0100_0000_01b3L;
    }
    return hash;
  }

  /** The shrink of what {@code draws} draws from {@code start}, where {@code fails} says. */
  private static <T> Trace traced(
      Function<Source, T> draws, Predicate<T> fails, TypedChoices start, int budget) {
    var candidates = new ArrayList<String>();
    var spanned = Choices.spanned(start);
    var unused = draws.apply(new Source(spanned));
    var shrunk =
        Shrinker.shrink(
            spanned.drawn(),
            candidate -> {
              candidates.add(candidate.text());
              return failing(draws, fails, candidate);
            },
            budget);
    return new Trace(candidates, shrunk);
  }

  private static <T> Optional<TypedChoices> failing(
      Function<Source, T> draws, Predicate<T> fails, TypedChoices candidate) {
    var source = Choices.spanned(candidate);
    try {
      return fails.test(draws.apply(new Source(source)))
          ? Optional.of(source.drawn())
          : Optional.empty();
    } catch (Choices.Overrun | Source.Rejected rejected) {
      return Optional.empty();
    }
  }

  /** A failure to shrink, from any start and within any budget. */
  private interface Scenario {
    Trace shrink(TypedChoices start, int budget);
  }

  private static <T> Scenario of(Domain<T> domain, Predicate<T> fails) {
    return (start, budget) ->
        traced(source -> source.draw(Spans.Label.DRAW, domain), fails, start, budget);
  }

  /** A property's two draws of {@code domain}, each in its span. */
  private static <T> Scenario twoDraws(Domain<T> domain, BiPredicate<T, T> fails) {
    Function<Source, List<T>> draws =
        source ->
            List.of(source.draw(Spans.Label.DRAW, domain), source.draw(Spans.Label.DRAW, domain));
    return (start, budget) ->
        traced(draws, two -> fails.test(two.get(0), two.get(1)), start, budget);
  }

  private record Pair(int number, boolean flag) {}

  private record Flagged(boolean flag, int digit) {}

  private record Digits(int first, int second) {}

  private record Nine(List<Integer> nine, int one) {}

  private record Lead(int first, int second, List<Integer> eight) {}

  private record Nested(int first, Digits rest) {}

  private record Three(int first, int second, int third) {}

  private record Six(int first, int second, int third, int fourth, int fifth, int sixth) {}

  private record Row(Six six, Three three) {}

  private record Words(String first, String second) {}

  private record Longs(long first, long second) {}

  private static IntegerDomain small() {
    return integers().atLeast(0).atMost(1000);
  }

  private static IntegerDomain digit() {
    return integers().atLeast(0).atMost(9);
  }

  private static Domain<Three> three(Domain<Integer> field) {
    return domain(field, field, field, Three::new);
  }

  private static long sum(Collection<Integer> items) {
    return items.stream().mapToLong(Integer::longValue).sum();
  }

  private static boolean threeAndFive(List<Pair> pairs) {
    return pairs.containsAll(List.of(new Pair(3, true), new Pair(5, false)));
  }

  private static boolean falls(List<Integer> items) {
    return IntStream.range(1, items.size()).anyMatch(at -> items.get(at - 1) > items.get(at) + 100);
  }

  /** By the contract's names for them. */
  private static final Map<String, Scenario> SCENARIOS =
      Map.ofEntries(
          Map.entry("sum", of(lists(small()), items -> sum(items) >= 3_500)),
          Map.entry("distinct", of(lists(small()), items -> new HashSet<>(items).size() >= 8)),
          Map.entry("falls", of(lists(small()), ShrinkTracesTest::falls)),
          Map.entry(
              "first above last",
              of(
                  lists(small()),
                  items -> items.size() >= 4 && items.get(0) > items.get(items.size() - 1))),
          Map.entry(
              "echoed",
              of(
                  lists(digit()),
                  items ->
                      items.size() >= 3 && items.get(0).equals(items.get(2)) && items.get(0) > 3)),
          Map.entry(
              "two equal",
              of(
                  three(digit()),
                  it -> it.first() == it.second() && it.first() >= 3 && it.third() < 5)),
          Map.entry(
              "two that differ",
              of(
                  three(small()),
                  it -> it.first() != it.second() && it.second() + it.third() > 900)),
          Map.entry(
              "pairs",
              of(lists(domain(digit(), booleans(), Pair::new)), ShrinkTracesTest::threeAndFive)),
          Map.entry(
              "two or more pairs",
              of(
                  lists(domain(digit(), booleans(), Pair::new)).ofSize(atLeast(2)),
                  ShrinkTracesTest::threeAndFive)),
          Map.entry(
              "picked size",
              of(
                  digit().flatMap(size -> lists(digit()).ofSize(size)),
                  row -> row.size() >= 2 && row.stream().anyMatch(item -> item >= 5))),
          Map.entry(
              "picked size that may pick no list",
              of(
                  digit().flatMap(ShrinkTracesTest::sevensUnderFour),
                  row -> row.stream().anyMatch(item -> item >= 5))),
          Map.entry(
              "rows",
              of(
                  lists(lists(digit()).ofSize(atMost(6))),
                  rows -> rows.stream().mapToInt(List::size).sum() >= 10)),
          Map.entry(
              "long rows",
              of(
                  lists(
                      domain(
                          domain(digit(), digit(), digit(), digit(), digit(), digit(), Six::new),
                          three(small()),
                          Row::new)),
                  rows -> rows.size() >= 2 && rows.get(1).six().first() > 4)),
          Map.entry("map", of(maps(digit(), small()), map -> sum(map.values()) >= 1_500)),
          Map.entry(
              "one of two",
              of(
                  lists(oneOf(small(), small().map(item -> item + 2_000))),
                  items -> items.stream().filter(item -> item >= 2_000).count() >= 2)),
          Map.entry(
              "centuries",
              of(
                  lists(integers().atLeast(0).atMost(3_000).edges(1_900, 2_000, 2_100)),
                  years ->
                      years.stream().filter(year -> year > 0 && year % 100 == 0).count() >= 2)),
          Map.entry(
              "evens",
              of(lists(small().filter(item -> item % 2 == 0)), items -> sum(items) >= 1_101)),
          Map.entry(
              "four characters", of(strings(), text -> text.codePointCount(0, text.length()) >= 4)),
          Map.entry(
              "words that differ",
              of(domain(strings(), strings(), Words::new), it -> !it.first().equals(it.second()))),
          Map.entry(
              "longs",
              of(
                  domain(longs(), longs(), Longs::new),
                  it -> (it.first() + it.second()) % 7 == 3 && it.first() > it.second())),
          Map.entry(
              "in order or not",
              of(lists(digit()).ofSize(2), List.of(List.of(2, 1), List.of(1, 2))::contains)),
          Map.entry(
              "only side by side",
              of(
                  lists(digit()).ofSize(3),
                  List.of(List.of(3, 2, 1), List.of(2, 3, 1), List.of(2, 1, 3))::contains)),
          Map.entry(
              "uneven rows side by side",
              of(
                  lists(lists(digit()).ofSize(atMost(6))),
                  List.of(
                          List.of(List.of(3), List.of(2, 2), List.of(1)),
                          List.of(List.of(2, 2), List.of(3), List.of(1)),
                          List.of(List.of(2, 2), List.of(1), List.of(3)))
                      ::contains)),
          Map.entry(
              "two items or one",
              of(lists(small()), List.of(List.of(400, 400), List.of(800))::contains)),
          Map.entry(
              "nine alike, then one",
              of(
                  domain(lists(digit()).ofSize(9), digit(), Nine::new),
                  List.of(
                          new Nine(Collections.nCopies(9, 3), 1),
                          new Nine(Collections.nCopies(9, 0), 1))
                      ::contains)),
          Map.entry(
              "two eights",
              of(
                  domain(lists(digit()).ofSize(8), lists(digit()).ofSize(8), List::of),
                  eights ->
                      eights.stream().allMatch(eight -> eight.stream().anyMatch(it -> it >= 5)))),
          Map.entry(
              "an eight with two",
              of(
                  domain(lists(digit()).ofSize(8), lists(digit()).ofSize(8), List::of),
                  eights ->
                      eights.get(0).get(0) >= 5
                          && eights.get(0).get(7) >= 5
                          && eights.get(1).stream().anyMatch(it -> it >= 5))),
          Map.entry(
              "lists in a record in order or not",
              of(domain(lists(digit()), lists(digit()), List::of), ShrinkTracesTest::listsInOrder)),
          Map.entry(
              "drawn lists in order or not",
              twoDraws(lists(digit()), (first, second) -> listsInOrder(List.of(first, second)))),
          Map.entry(
              "fields in order or not",
              of(
                  domain(digit(), digit(), Digits::new),
                  List.of(new Digits(2, 1), new Digits(1, 2))::contains)),
          Map.entry(
              "draws in order or not",
              twoDraws(digit(), (first, second) -> first + second == 3 && first > 0 && second > 0)),
          Map.entry(
              "draws that differ", twoDraws(strings(), (first, second) -> !first.equals(second))),
          Map.entry(
              "two long rows or one",
              of(
                  lists(lists(digit()).ofSize(9)),
                  List.of(
                          List.of(Collections.nCopies(9, 3)),
                          Collections.nCopies(2, Collections.nCopies(9, 3)))
                      ::contains)),
          Map.entry(
              "a field and the next one's",
              of(
                  domain(digit(), domain(digit(), digit(), Digits::new), Nested::new),
                  List.of(new Nested(5, new Digits(3, 0)), new Nested(3, new Digits(5, 0)))
                      ::contains)),
          Map.entry(
              "one century",
              of(
                  integers().atLeast(0).atMost(3_000).edges(1_900, 2_000, 2_100),
                  year -> year == 2_000 || year == 2_100)),
          Map.entry(
              "three flags",
              of(lists(booleans()).ofSize(3), flags -> Collections.frequency(flags, true) >= 2)),
          Map.entry(
              "two flagged digits",
              of(
                  lists(domain(booleans(), digit(), Flagged::new)).ofSize(2),
                  two -> two.containsAll(List.of(new Flagged(true, 2), new Flagged(false, 5))))),
          Map.entry(
              "two pairs of digits",
              of(
                  lists(domain(digit(), digit(), Digits::new)).ofSize(2),
                  two -> two.containsAll(List.of(new Digits(1, 9), new Digits(0, 3))))),
          Map.entry(
              "two digits, then an eight",
              of(
                  domain(digit(), digit(), lists(digit()).ofSize(8), Lead::new),
                  lead ->
                      lead.second() >= 1 && lead.eight().get(0) >= 5 && lead.eight().get(7) >= 5)));

  /** [[2, 2], [1]], or the two the other way round, or [[], [2, 2]]. */
  private static boolean listsInOrder(List<List<Integer>> two) {
    return List.of(
            List.of(List.of(2, 2), List.of(1)),
            List.of(List.of(1), List.of(2, 2)),
            List.of(List.of(), List.of(2, 2)))
        .contains(two);
  }

  /** Two sevens where the size is under 4, which draws no list. */
  private static Domain<List<Integer>> sevensUnderFour(int size) {
    var list = lists(digit()).ofSize(Math.max(size, 4));
    return domain(source -> size < 4 ? List.of(7, 7) : source.draw(list));
  }

  @Test
  void spikeWritesEachTrace() throws Exception {
    var lines = new ArrayList<String>();
    for (var trace : TRACES) {
      var name = trace.get("scenario").asString();
      var start = TypedChoices.parse(trace.get("start").asString());
      var got = SCENARIOS.get(name).shrink(start, Settings.SHRINK_BUDGET);
      lines.add(
          name
              + "\t"
              + trace.get("runs").asInt()
              + "\t"
              + got.summary()
              + "\t"
              + trace.get("found").asString());
    }
    java.nio.file.Files.write(
        java.nio.file.Path.of(System.getenv().getOrDefault("SPIKE_TRACES", "/tmp/traces.tsv")),
        lines);
  }

  @Test
  void eachShrinkFollowsItsTrace() {
    var ran = new ArrayList<String>();
    var expected = new ArrayList<String>();
    for (var trace : TRACES) {
      var name = trace.get("scenario").asString();
      var start = TypedChoices.parse(trace.get("start").asString());
      ran.add(name + ": " + SCENARIOS.get(name).shrink(start, Settings.SHRINK_BUDGET).summary());
      expected.add(
          "%s: %d runs, %d steps, %s, %s"
              .formatted(
                  name,
                  trace.get("runs").asInt(),
                  trace.get("steps").asInt(),
                  trace.get("found").asString(),
                  trace.get("candidates").asString()));
    }
    assertThat(ran).containsExactlyElementsOf(expected);
  }

  /**
   * A character Java counts as two, swapped for two {@code a}s, is progress, so another round runs:
   * it sets the character before to {@code a} as well. Not in the contract, as Rust counts bytes.
   */
  @Test
  void aCharacterSwappedForTwoIsProgress() {
    var start = TypedChoices.parse("1/1 60/1112063 1/1 126464/1112063 0/1");
    var first = new Source(Choices.replay(start)).draw(strings());
    var letter = first.substring(0, 1);
    var swapped = of(strings(), Set.of(first, letter + "aa")::contains).shrink(start, 2_000);
    assertThat(swapped.shrunk().choices().text())
        .isEqualTo("1/1 60/1112063 1/1 0/1112063 1/1 0/1112063 0/1");
    assertThat(swapped.candidates()).contains("1/1 0/1112063 1/1 0/1112063 1/1 0/1112063 0/1");
  }

  /** A budget stops a shrink where it is, and no run goes past it. */
  @Test
  void eachBudgetRunsAPrefixOfTheWholeShrinkAndNoMore() {
    for (var trace : TRACES) {
      if (trace.get("runs").asInt() <= 150) {
        var scenario = SCENARIOS.get(trace.get("scenario").asString());
        var start = TypedChoices.parse(trace.get("start").asString());
        var whole = scenario.shrink(start, Settings.SHRINK_BUDGET).candidates();
        for (int budget = 0; budget <= whole.size() + 1; budget++) {
          assertThat(scenario.shrink(start, budget).candidates())
              .as("%s within %d runs", trace.get("scenario"), budget)
              .isEqualTo(whole.subList(0, Math.min(budget, whole.size())));
        }
      }
    }
  }

  private static final List<JsonNode> TRACES =
      StreamSupport.stream(
              JsonMapper.shared()
                  .readTree(Path.of("contract/v1.json").toFile())
                  .get("shrinks")
                  .get("traces")
                  .spliterator(),
              false)
          .toList();
}
