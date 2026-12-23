package io.proptastic;

import static io.proptastic.Proptastic.*;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Settings;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The public shrinking challenge, github.com/jlink/shrinking-challenge: eleven failures that are
 * hard to shrink, each written here from its description alone, shrunk from many seeds as the
 * runner shrinks one. {@code PROPTASTIC_CHALLENGE_SEEDS=1000} takes that many seeds, from {@code
 * PROPTASTIC_CHALLENGE_FROM} on, and prints what each check's failures shrank to and what that
 * cost, as our docs' results are measured. Rust's test of the same checks looks for anything
 * simpler that fails.
 */
class ShrinkingChallengeTest {
  private static final @Nullable String MEASURING = System.getenv("PROPTASTIC_CHALLENGE_SEEDS");

  private static final int SEEDS = MEASURING == null ? 50 : Integer.parseInt(MEASURING);

  private static final long FROM =
      Long.parseLong(System.getenv().getOrDefault("PROPTASTIC_CHALLENGE_FROM", "1"));

  /** One seed's failure, shrunk: the value it ended at, its choices before and after, the runs. */
  private record Ended(String value, int before, int after, int runs) {}

  /** What each seed's failure ended at, where `body` draws a try and `fails` says. */
  private static <T> List<Ended> shrunk(Function<Source, T> body, Predicate<T> fails) {
    var ends = new ArrayList<Ended>();
    for (long seed = FROM; seed < FROM + SEEDS; seed++) {
      var start = start(body, seed, fails);
      if (start != null) {
        var test = Shrinker.Test.seeing(candidate -> ran(body, fails, candidate));
        var result = Shrinker.shrinkRelated(start, test, Settings.SHRINK_BUDGET);
        var smallest = body.apply(new Source(Choices.replay(result.choices())));
        ends.add(
            new Ended(
                String.valueOf(smallest), start.size(), result.choices().size(), result.runs()));
      }
    }
    return ends;
  }

  private static <T> Shrinker.Ran ran(
      Function<Source, T> body, Predicate<T> fails, TypedChoices candidate) {
    var choices = Choices.spanned(candidate);
    try {
      boolean failed = fails.test(body.apply(new Source(choices)));
      return new Shrinker.Ran(choices.drawn(), failed);
    } catch (Choices.Overrun | Source.Rejected rejected) {
      return new Shrinker.Ran(choices.drawn(), false);
    }
  }

  /** The first of 10,000 tries from `seed` that fails, its spans kept, or null if none does. */
  private static <T> @Nullable TypedChoices start(
      Function<Source, T> body, long seed, Predicate<T> fails) {
    var random = new SplittableRandom(seed);
    for (int each = 0; each < 10_000; each++) {
      var choices = Choices.random(random.split());
      try {
        if (fails.test(body.apply(new Source(choices)))) {
          return requireNonNull(ran(body, fails, choices.drawn()).drawn());
        }
      } catch (Source.Rejected rejected) {
        // another try
      }
    }
    return null;
  }

  private static <T> T draw(Source source, Domain<T> domain) {
    return source.draw(Spans.Label.DRAW, domain);
  }

  /**
   * Holds that every seed's failure ended at {@code smallest}, or, where a person measures, prints
   * what they ended at.
   */
  private static void every(String name, String smallest, List<Ended> ends) {
    var counts = new TreeMap<String, Integer>();
    ends.forEach(end -> counts.merge(end.value(), 1, Integer::sum));
    if (MEASURING == null) {
      assertThat(counts).isEqualTo(Map.of(smallest, SEEDS));
      return;
    }
    System.out.printf(
        "%s: %d failures, %d ways to end, %.1f choices to %.1f, %.0f runs, %d at most%n",
        name,
        ends.size(),
        counts.size(),
        ends.stream().mapToInt(Ended::before).average().orElse(0),
        ends.stream().mapToInt(Ended::after).average().orElse(0),
        ends.stream().mapToInt(Ended::runs).average().orElse(0),
        ends.stream().mapToInt(Ended::runs).max().orElse(0));
    counts.entrySet().stream()
        .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
        .limit(5)
        .forEach(end -> System.out.println("  " + end.getValue() + "  " + end.getKey()));
  }

  @Test
  void bound5() {
    var shorts = lists(integers().atLeast(Short.MIN_VALUE).atMost(Short.MAX_VALUE));
    Function<List<Integer>, Integer> sum =
        list -> (int) (short) list.stream().mapToInt(Integer::intValue).sum();
    every(
        "bound5",
        "[[], [], [], [-1], [-32768]]",
        shrunk(
            source -> Stream.generate(() -> draw(source, shorts)).limit(5).toList(),
            all ->
                all.stream().allMatch(list -> sum.apply(list) < 256)
                    && sum.apply(all.stream().map(sum).toList()) >= 5 * 256));
  }

  /** A number, or two expressions added or divided. */
  record Exp(String kind, int number, List<Exp> parts) {
    boolean dividesByALiteral0() {
      return (kind.equals("/") && parts.get(1).equals(number(0)))
          || parts.stream().anyMatch(Exp::dividesByALiteral0);
    }

    static Exp number(int number) {
      return new Exp("", number, List.of());
    }

    int value() {
      return switch (kind) {
        case "+" -> parts.get(0).value() + parts.get(1).value();
        case "/" -> parts.get(0).value() / parts.get(1).value();
        default -> number;
      };
    }

    @Override
    public String toString() {
      return parts.isEmpty()
          ? "" + number
          : "(" + parts.get(0) + " " + kind + " " + parts.get(1) + ")";
    }
  }

  private static Exp exp(Source source, int depth) {
    int kind = depth == 0 ? 0 : source.draw(integers().atLeast(0).atMost(2));
    if (kind == 0) {
      return Exp.number(source.draw(integers()));
    }
    var parts = List.of(exp(source, depth - 1), exp(source, depth - 1));
    return new Exp(kind == 1 ? "+" : "/", 0, parts);
  }

  @Test
  void calculator() {
    every(
        "calculator",
        "(0 / (0 + 0))",
        shrunk(
            source -> exp(source, 4),
            exp -> {
              if (exp.dividesByALiteral0()) {
                return false;
              }
              try {
                exp.value();
                return false;
              } catch (ArithmeticException divided) {
                return true;
              }
            }));
  }

  @Test
  void coupling() {
    var indexes = lists(integers().atLeast(0).atMost(10));
    every(
        "coupling",
        "[1, 0]",
        shrunk(
            source -> draw(source, indexes),
            list -> {
              if (list.stream().anyMatch(each -> each >= list.size())) {
                return false;
              }
              for (int i = 0; i < list.size(); i++) {
                if (list.get(i) != i && list.get(list.get(i)) == i) {
                  return true;
                }
              }
              return false;
            }));
  }

  record Deleted(List<Integer> list, Integer number) {}

  @Test
  void deletion() {
    every(
        "deletion",
        "Deleted[list=[0, 0], number=0]",
        shrunk(
            source -> new Deleted(draw(source, lists(integers())), draw(source, integers())),
            it -> {
              var left = new ArrayList<>(it.list());
              left.remove((Object) it.number());
              return left.contains(it.number());
            }));
  }

  record Pair(int a, int b) {
    int apart() {
      return Math.abs(a - b);
    }
  }

  private static Pair pair(Source source) {
    return new Pair(draw(source, integers().atLeast(1)), draw(source, integers().atLeast(1)));
  }

  @Test
  void difference() {
    every(
        "difference 1",
        "Pair[a=10, b=10]",
        shrunk(ShrinkingChallengeTest::pair, pair -> pair.a() >= 10 && pair.apart() == 0));
    every(
        "difference 2",
        "Pair[a=10, b=6]",
        shrunk(
            ShrinkingChallengeTest::pair,
            pair -> pair.a() >= 10 && pair.apart() >= 1 && pair.apart() <= 4));
    every(
        "difference 3",
        "Pair[a=10, b=9]",
        shrunk(ShrinkingChallengeTest::pair, pair -> pair.a() >= 10 && pair.apart() == 1));
  }

  @Test
  void distinct() {
    every(
        "distinct",
        "[0, 1, -1]",
        shrunk(source -> draw(source, lists(integers())), list -> new HashSet<>(list).size() >= 3));
  }

  @Test
  void largeUnionList() {
    every(
        "large union list",
        "[[0, 1, -1, 2, -2]]",
        shrunk(
            source -> draw(source, lists(lists(integers()))),
            lists -> lists.stream().flatMap(List::stream).distinct().count() > 4));
  }

  @Test
  void lengthList() {
    var lists =
        integers()
            .atLeast(1)
            .atMost(100)
            .flatMap(length -> lists(integers().atLeast(0).atMost(1000)).ofSize(length));
    every(
        "length list",
        "[900]",
        shrunk(source -> draw(source, lists), list -> list.stream().anyMatch(each -> each >= 900)));
  }

  @Test
  void nestedLists() {
    every(
        "nested lists",
        "[[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]]",
        shrunk(
            source -> draw(source, lists(lists(integers()))),
            lists -> lists.stream().mapToInt(List::size).sum() > 10));
  }

  @Test
  void reverse() {
    every(
        "reverse",
        "[0, 1]",
        shrunk(
            source -> draw(source, lists(integers())),
            list -> {
              var reversed = new ArrayList<>(list);
              java.util.Collections.reverse(reversed);
              return !reversed.equals(list);
            }));
  }

  record Heap(int top, @Nullable Heap left, @Nullable Heap right) {}

  private static @Nullable Heap heap(Source source, int least, int depth) {
    if (depth == 0 || !source.flag(0.5)) {
      return null;
    }
    int top = source.draw(integers().atLeast(least));
    return new Heap(top, heap(source, top, depth - 1), heap(source, top, depth - 1));
  }

  private static @Nullable Heap merged(@Nullable Heap a, @Nullable Heap b) {
    if (a == null || b == null) {
      return a == null ? b : a;
    }
    return a.top() <= b.top()
        ? new Heap(a.top(), merged(a.right(), b), a.left())
        : new Heap(b.top(), merged(b.right(), a), b.left());
  }

  /** Every number in the heap, in no order: the right side before the left. */
  private static void numbers(@Nullable Heap heap, List<Integer> all) {
    if (heap != null) {
      all.add(heap.top());
      numbers(heap.right(), all);
      numbers(heap.left(), all);
    }
  }

  @Test
  void wrongHeap() {
    every(
        "wrong heap",
        "Optional[Heap[top=0, left=null, right=Heap[top=0, left=Heap[top=0, left=null, right=null], right=Heap[top=1, left=null, right=null]]]]",
        shrunk(
            source -> java.util.Optional.ofNullable(heap(source, 0, 6)),
            given -> {
              if (given.isEmpty()) {
                return false;
              }
              // Wrong: only the top is taken in order.
              var list = new ArrayList<>(List.of(given.get().top()));
              numbers(merged(given.get().left(), given.get().right()), list);
              return !list.equals(list.stream().sorted().toList());
            }));
  }
}
