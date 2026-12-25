package io.proptastic;

import static io.proptastic.Proptastic.*;
import static io.proptastic.Traces.assertTrace;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import io.proptastic.core.Show;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Each try the explain phase makes beyond decision 60's, and what it says, held to a trace: a part
 * of a value drawn as its simplest then afresh, those left out drawn afresh together (decision
 * 192), and an earlier draw drawn afresh with a later one made to follow it (decision 193).
 */
class ExplainTracesTest {
  private static final long SEED = 0x5eedL;

  private static final Show SHOW = Show.anywhere();

  /** A property's draws, each try going as `went` says, every try written down. */
  private static final class Fake implements Trial {
    private final List<Domain<?>> draws;
    private final Function<Object[], Tried> went;
    private final int redraws;
    private final List<String> lines = new ArrayList<>();
    private Predicate<Object[]> drawable = values -> true;

    Fake(List<Domain<?>> draws, Function<Object[], Tried> went, int redraws) {
      this.draws = draws;
      this.went = went;
      this.redraws = redraws;
    }

    /** This, with values `drawable` doesn't hold for rejected, as a filter across draws would. */
    Fake drawableIf(Predicate<Object[]> drawable) {
      this.drawable = drawable;
      return this;
    }

    @Override
    public Object @Nullable [] draw(Choices choices) {
      var values = drawEach(choices);
      return values == null || !drawable.test(values) ? null : values;
    }

    private Object @Nullable [] drawEach(Choices choices) {
      var source = new Source(choices);
      var values = new Object[draws.size()];
      try {
        for (int place = 0; place < values.length; place++) {
          values[place] = source.draw(Spans.Label.DRAW, draws.get(place));
        }
      } catch (Source.Rejected rejected) {
        return null;
      }
      return values;
    }

    @Override
    public Went run(Choices choices) {
      var values = draw(choices);
      var tried = values == null ? Tried.REJECTED : went.apply(values);
      lines.add((values == null ? "rejected" : shown(values)) + " " + tried);
      return new Went(tried, choices.drawn());
    }

    @Override
    public Show show() {
      return SHOW;
    }

    @Override
    public int redraws() {
      return redraws;
    }

    /** The draws `choices` give, each with its span, as a shrunk failure keeps them. */
    Relations.Draws drawn(List<@Nullable String> names, long... choices) {
      var replay = Choices.spanned(TypedChoices.untyped(choices));
      var values = drawEach(replay);
      assertThat(values).isNotNull();
      return new Relations.Draws(replay.drawn(), values, names);
    }

    /** Each try, then what it says. */
    String trace(String said) {
      var trace = new StringBuilder();
      lines.forEach(line -> trace.append(line).append('\n'));
      // a record of this class's, named as it reads in any copy of the class
      return trace
          .append("says ")
          .append(said)
          .append('\n')
          .toString()
          .replaceAll("new \\w+\\.(?<record>\\w+)\\(", "new ${record}(");
    }
  }

  private static String shown(Object[] values) {
    var each = new ArrayList<String>();
    for (var value : values) {
      each.add(SHOW.value(value));
    }
    return String.join(", ", each);
  }

  /** How `Parts` says each draw of `drawn`, the draws at `free` left whole. */
  private static String parts(Fake fake, Relations.Draws drawn, List<Integer> free) {
    var ways = Parts.parts(fake, drawn, free, SEED);
    var each = new ArrayList<String>();
    for (int place = 0; place < ways.size(); place++) {
      each.add(SHOW.value(drawn.values()[place], ways.get(place), 0, 200));
    }
    return fake.trace(String.join(", ", each));
  }

  private static Trial.Tried failsIf(boolean fails) {
    return fails ? Trial.Tried.FAILED : Trial.Tried.PASSED;
  }

  private static final Domain<Integer> BYTE = integers().atLeast(0).atMost(255);

  private static final List<@Nullable String> ONE = Arrays.asList("xs");

  @SuppressWarnings("unchecked") // the draws are lists of numbers
  private static List<Integer> list(Object value) {
    return (List<Integer>) value;
  }

  @Test
  void aListsElementsThatDidntMatter() {
    var fake =
        new Fake(
            List.of(lists(BYTE)),
            values -> failsIf(list(values[0]).size() >= 3 && list(values[0]).get(2) == 0),
            4);
    assertTrace("parts-elements", parts(fake, fake.drawn(ONE, 1, 0, 1, 0, 1, 0, 0), List.of()));
  }

  /** A part at 9 or more fails: its simplest, 0, passes, so it's kept. */
  @Test
  void aPartIsTriedAtItsSimplestFirst() {
    var fake =
        new Fake(
            List.of(lists(integers().atLeast(0).atMost(1_000_000))),
            values -> failsIf(!list(values[0]).isEmpty() && list(values[0]).get(0) >= 9),
            4);
    assertTrace("parts-simplest", parts(fake, fake.drawn(ONE, 1, 9, 0), List.of()));
  }

  /** Either may be anything, but not both: one of them has to be 0. */
  @Test
  void partsThatDontMatterOnlyAlone() {
    var fake =
        new Fake(
            List.of(lists(BYTE)),
            values -> {
              var xs = list(values[0]);
              return failsIf(xs.size() == 2 && (xs.get(0) == 0 || xs.get(1) == 0));
            },
            4);
    assertTrace("parts-together", parts(fake, fake.drawn(ONE, 1, 0, 1, 0, 0), List.of()));
  }

  record Pair(int left, int right) {}

  /** A record's component, in a list; and a whole element, whose components aren't tried. */
  @Test
  void aRecordsComponents() {
    var pairs = lists(domain(BYTE, BYTE, Pair::new));
    var fake =
        new Fake(
            List.of(pairs),
            values -> {
              @SuppressWarnings("unchecked") // a list of pairs
              var drawn = (List<Pair>) values[0];
              return failsIf(drawn.size() >= 2 && drawn.get(0).right() >= 6);
            },
            4);
    assertTrace("parts-record", parts(fake, fake.drawn(ONE, 1, 0, 6, 1, 0, 0, 0), List.of()));
  }

  /** A part whose redraw shows in two items of the value can't be left out as one. */
  @Test
  void aPartShownTwice() {
    var twice = domain(BYTE, BYTE, (left, right) -> List.of(left, left, right));
    var fake = new Fake(List.of(twice), values -> failsIf(list(values[0]).get(2) == 0), 4);
    assertTrace("parts-twice", parts(fake, fake.drawn(ONE, 0, 0), List.of()));
  }

  /** Tries a filter rejects aren't counted: too few counted say nothing. */
  @Test
  void rejectedTriesAreNotCounted() {
    var fake =
        new Fake(
            List.of(lists(BYTE)),
            values -> {
              var xs = list(values[0]);
              if (xs.size() == 2 && xs.get(0) % 4 != 0) {
                return Trial.Tried.REJECTED;
              }
              return failsIf(xs.size() == 2);
            },
            6);
    assertTrace("parts-rejected", parts(fake, fake.drawn(ONE, 1, 0, 1, 0, 0), List.of()));
  }

  /** A draw `fails for any:` names is left whole, its parts not tried; the other's are. */
  @Test
  void aFreeDrawsPartsAreNotTried() {
    var fake =
        new Fake(
            List.of(lists(BYTE), lists(BYTE)),
            values -> failsIf(list(values[1]).size() == 2 && list(values[1]).get(1) == 0),
            4);
    var drawn = fake.drawn(Arrays.asList("xs", "ys"), 1, 7, 0, 1, 0, 1, 0, 0);
    assertTrace("parts-free", parts(fake, drawn, List.of(0)));
  }

  /** The parts of a draw before one `fails for any:` names are tried. */
  @Test
  void aDrawBeforeAFreeOne() {
    var fake =
        new Fake(
            List.of(lists(BYTE), lists(BYTE)),
            values -> failsIf(list(values[0]).size() == 2 && list(values[0]).get(1) == 0),
            4);
    var drawn = fake.drawn(Arrays.asList("xs", "ys"), 1, 0, 1, 0, 0, 1, 7, 0);
    assertTrace("parts-before-free", parts(fake, drawn, List.of(1)));
  }

  /** At most 16 parts are tried, the outermost first. */
  @Test
  void atMostSixteenParts() {
    var choices = new long[41];
    for (int at = 0; at < 40; at += 2) {
      choices[at] = 1;
    }
    var fake = new Fake(List.of(lists(BYTE)), values -> failsIf(list(values[0]).size() == 20), 2);
    assertTrace("parts-most", parts(fake, fake.drawn(ONE, choices), List.of()));
  }

  @Test
  void aSetsElementsAreNotParts() {
    var fake = new Fake(List.of(sets(BYTE)), values -> Trial.Tried.FAILED, 4);
    assertTrace("parts-set", parts(fake, fake.drawn(ONE, 1, 0, 1, 1, 0), List.of()));
  }

  /**
   * What `[0, 7]` prints where only the 7 mattered, and the first `rejected` of the draws that take
   * the 7 afresh, to see whether the 0 is its part's alone (decision 217), can't be drawn.
   */
  private static String withDrawsRejected(int rejected) {
    var afresh = new AtomicInteger();
    var fake =
        new Fake(
                List.of(lists(BYTE)),
                values -> failsIf(list(values[0]).size() == 2 && list(values[0]).get(1) == 7),
                4)
            .drawableIf(
                values -> list(values[0]).get(1) == 7 || afresh.incrementAndGet() > rejected);
    var drawn = fake.drawn(ONE, 1, 0, 1, 7, 0);
    return SHOW.value(drawn.values()[0], Parts.parts(fake, drawn, List.of(), SEED).get(0), 0, 200);
  }

  @Test
  void anItemIsLeftOutWhereAtLeastHalfTheDrawsBesideItCount() {
    assertThat(withDrawsRejected(0)).isEqualTo("[_, 7]");
    assertThat(withDrawsRejected(2)).isEqualTo("[_, 7]");
    assertThat(withDrawsRejected(3)).isEqualTo("[0, 7]");
  }

  /** What's beside a part is drawn from a stream of its own, the same one in every edition. */
  @Test
  void whatsBesideAPartIsDrawnFromItsOwnStream() {
    var beside = new ArrayList<Integer>();
    var fake =
        new Fake(
                List.of(lists(BYTE)),
                values -> failsIf(list(values[0]).size() == 2 && list(values[0]).get(1) == 7),
                4)
            .drawableIf(
                values -> list(values[0]).get(1) == 7 || beside.add(list(values[0]).get(1)));
    Parts.parts(fake, fake.drawn(ONE, 1, 0, 1, 7, 0), List.of(), SEED);
    assertThat(beside.subList(0, 4)).containsExactly(211, 0, 2, 134);
  }

  /** Choices the draws can't be drawn from have no parts to try. */
  @Test
  void undrawableChoicesHaveNoParts() {
    var fake =
        new Fake(List.of(lists(BYTE.filter(each -> each > 0))), values -> Trial.Tried.FAILED, 4);
    var replay = Choices.spanned(TypedChoices.untyped(1, 0, 0));
    var drawn = new Relations.Draws(replay.drawn(), new Object[] {List.of(0)}, ONE);
    assertTrace("parts-undrawable", parts(fake, drawn, List.of()));
  }

  record Outer(Pair pair, int count) {}

  /** A part inside one left out, though it starts where that one does, isn't tried. */
  @Test
  void aPartInsideOneLeftOutIsNotTried() {
    var outers = domain(domain(BYTE, BYTE, Pair::new), BYTE, Outer::new);
    var fake = new Fake(List.of(outers), values -> failsIf(((Outer) values[0]).count() >= 3), 4);
    assertTrace("parts-inside", parts(fake, fake.drawn(ONE, 4, 5, 3), List.of()));
  }

  /** Shrunk choices that can't be drawn again have no parts to try. */
  @Test
  void shrunkChoicesThatCantBeDrawnHaveNoParts() {
    var fake =
        new Fake(List.of(lists(BYTE)), values -> failsIf(list(values[0]).size() == 3), 4)
            .drawableIf(values -> list(values[0]).get(0) != 5);
    assertTrace(
        "parts-shrunk-undrawable", parts(fake, fake.drawn(ONE, 1, 5, 1, 0, 1, 0, 0), List.of()));
  }

  /** A part whose only counted try changed it, the rest rejected, isn't one left out. */
  @Test
  void onePartsTooFewCountedTries() {
    var fake =
        new Fake(
            List.of(lists(BYTE)),
            values -> {
              var xs = list(values[0]);
              if (xs.get(0) != 0 && xs.get(0) != 5) {
                return Trial.Tried.REJECTED;
              }
              return failsIf(xs.size() >= 3 && xs.get(2) == 0);
            },
            4);
    assertTrace("parts-few", parts(fake, fake.drawn(ONE, 1, 5, 1, 0, 1, 0, 0), List.of()));
  }

  /** Values changed in one item of one draw are changed there; in two draws, in more. */
  @Test
  void whereValuesChanged() {
    var fake = new Fake(List.of(lists(BYTE), lists(BYTE)), values -> Trial.Tried.FAILED, 4);
    Object[] values = {List.of(1, 2), List.of(3, 4)};
    assertThat(Parts.changed(fake, values, new Object[] {List.of(1, 2), List.of(3, 8)}))
        .isEqualTo(new Parts.Place(1, new int[] {1}));
    var both = Parts.changed(fake, values, new Object[] {List.of(1, 9), List.of(3, 8)});
    assertThat(both).isNotNull();
    assertThat(both.more()).isTrue();
    assertThat(Parts.changed(fake, values, values)).isNull();
  }

  // ---- relations

  private static final Domain<Integer> INTS = integers();

  private static final List<@Nullable String> AB = Arrays.asList("a", "b");

  private static long choice(Domain<Integer> domain, int value) {
    return domain.plainChoices(value)[0];
  }

  /** How `Relations` says each draw of `drawn`, none kept. */
  private static String related(Fake fake, Relations.Draws drawn, boolean... kept) {
    var flags = kept.length == 0 ? new boolean[drawn.values().length] : kept;
    var said = Relations.related(fake, drawn, flags, SEED);
    return fake.trace(String.valueOf(said));
  }

  private static int number(Object value) {
    return (Integer) value;
  }

  private static Fake pair(java.util.function.BiPredicate<Integer, Integer> fails) {
    return new Fake(
        List.of(INTS, INTS),
        values -> failsIf(fails.test(number(values[0]), number(values[1]))),
        4);
  }

  @Test
  void equalDraws() {
    var fake = pair(Integer::equals);
    var drawn = fake.drawn(AB, choice(INTS, 0), choice(INTS, 0));
    assertTrace("relations-equal", related(fake, drawn));
  }

  @Test
  void oneMore() {
    var fake = pair((earlier, later) -> later == earlier + 1);
    assertTrace("relations-next", related(fake, fake.drawn(AB, choice(INTS, 0), choice(INTS, 1))));
  }

  @Test
  void oneLess() {
    var fake = pair((earlier, later) -> later == earlier - 1);
    assertTrace(
        "relations-previous", related(fake, fake.drawn(AB, choice(INTS, 0), choice(INTS, -1))));
  }

  @Test
  void negated() {
    var fake = pair((earlier, later) -> earlier != 0 && later == -earlier);
    assertTrace(
        "relations-negated", related(fake, fake.drawn(AB, choice(INTS, 1), choice(INTS, -1))));
  }

  /** `b = a` would read as failing for any `a`, but it fails only from 3. */
  @Test
  void onlyForSomeValues() {
    var fake = pair((earlier, later) -> earlier.equals(later) && earlier >= 3);
    assertTrace("relations-some", related(fake, fake.drawn(AB, choice(INTS, 3), choice(INTS, 3))));
  }

  @Test
  void notWithoutNames() {
    var fake = pair(Integer::equals);
    var unnamed = fake.drawn(Arrays.asList("a", null), choice(INTS, 0), choice(INTS, 0));
    var said = related(fake, unnamed);
    var first = fake.drawn(Arrays.asList(null, "b"), choice(INTS, 0), choice(INTS, 0));
    assertTrace("relations-names", said + related(fake, first));
  }

  @Test
  void notBetweenTypes() {
    var fake =
        new Fake(
            List.of(INTS, longs()), values -> failsIf(number(values[0]) == (Long) values[1]), 4);
    assertTrace("relations-types", related(fake, fake.drawn(AB, 0, 0)));
  }

  @Test
  void notWithADrawKept() {
    var fake = pair(Integer::equals);
    var drawn = fake.drawn(AB, choice(INTS, 0), choice(INTS, 0));
    var said = related(fake, drawn, true, false) + related(fake, drawn, false, true);
    assertTrace("relations-kept", said);
  }

  @Test
  void textOnlyWhenEqual() {
    var fake =
        new Fake(List.of(strings(), strings()), values -> failsIf(values[0].equals(values[1])), 4);
    assertTrace("relations-text", related(fake, fake.drawn(AB, 0, 0)));
  }

  /** `c` follows `a`, the first earlier draw it follows, though it follows `b` too. */
  @Test
  void theFirstEarlierDraw() {
    var fake =
        new Fake(
            List.of(INTS, INTS, INTS),
            values -> failsIf(number(values[1]) == 0 && number(values[2]) == number(values[0]) + 1),
            4);
    var drawn =
        fake.drawn(Arrays.asList("a", "b", "c"), choice(INTS, 0), choice(INTS, 0), choice(INTS, 1));
    assertTrace("relations-first", related(fake, drawn));
  }

  @Test
  void atMostFour() {
    var bit = integers().atLeast(0).atMost(1);
    var fake =
        new Fake(
            List.of(bit, bit, bit, bit, bit, bit),
            values ->
                failsIf(
                    values[0].equals(values[1])
                        && values[2].equals(values[3])
                        && values[4].equals(values[5])),
            4);
    var drawn = fake.drawn(Arrays.asList("a", "b", "c", "d", "e", "f"), 0, 0, 0, 0, 0, 0);
    assertTrace("relations-most", related(fake, drawn));
  }

  /** Tries a filter rejects aren't counted, and one that passes says no. */
  @Test
  void rejectedAndPassingTries() {
    var rejecting =
        new Fake(
            List.of(INTS, INTS),
            values ->
                number(values[0]) % 3 != 0
                    ? Trial.Tried.REJECTED
                    : failsIf(values[0].equals(values[1])),
            6);
    var said = related(rejecting, rejecting.drawn(AB, choice(INTS, 0), choice(INTS, 0)));
    var passing =
        new Fake(
            List.of(INTS, INTS),
            values -> failsIf(values[0].equals(values[1]) && number(values[0]) < 1000),
            6);
    assertTrace(
        "relations-tries",
        said + related(passing, passing.drawn(AB, choice(INTS, 0), choice(INTS, 0))));
  }

  /** Choices the draws can't be drawn from relate nothing. */
  @Test
  void undrawableChoicesRelateNothing() {
    var positive = INTS.filter(each -> each > 0);
    var fake = new Fake(List.of(positive, positive), values -> Trial.Tried.FAILED, 4);
    var replay = Choices.spanned(TypedChoices.untyped(0, 0));
    var drawn = new Relations.Draws(replay.drawn(), new Object[] {0, 0}, AB);
    assertTrace("relations-undrawable", related(fake, drawn));
  }

  /** A draw that drew null has no type to share, so holds no relation, even to another null. */
  @Test
  void nullsAreNotRelated() {
    var fake = pair(Integer::equals);
    var draws = new Relations.Draws(TypedChoices.empty(), new Object[2], AB);
    assertThat(draws.relation(fake, 0, 1)).isNull();
  }

  /** `c` follows `b`, drawn afresh from a stream of the pair's own. */
  @Test
  void aLaterPairDrawsItsOwn() {
    var fake =
        new Fake(
            List.of(INTS, INTS, INTS),
            values -> failsIf(number(values[2]) == number(values[1]) + 1),
            4);
    var drawn =
        fake.drawn(Arrays.asList("a", "b", "c"), choice(INTS, 5), choice(INTS, 0), choice(INTS, 1));
    assertTrace("relations-later", related(fake, drawn));
  }

  /** Half the tries counted, the rest rejected, is enough to say a relation. */
  @Test
  void halfCountedIsEnough() {
    var calls = new int[1];
    var fake =
        new Fake(
            List.of(INTS, INTS),
            values -> calls[0]++ < 2 ? Trial.Tried.FAILED : Trial.Tried.REJECTED,
            4);
    var drawn = fake.drawn(AB, choice(INTS, 3), choice(INTS, 3));
    assertTrace("relations-half", related(fake, drawn));
  }

  /** Shrunk choices that can't be drawn again relate nothing, though fresh ones could be. */
  @Test
  void shrunkChoicesThatCantBeDrawnRelateNothing() {
    var fake = pair(Integer::equals).drawableIf(values -> number(values[0]) != 5);
    var drawn = fake.drawn(AB, choice(INTS, 5), choice(INTS, 5));
    assertTrace("relations-shrunk-undrawable", related(fake, drawn));
  }

  /**
   * An earlier draw drawn afresh as values that can't be drawn isn't counted: here its simplest.
   */
  @Test
  void aFreshDrawThatCantBeDrawnIsNotCounted() {
    var fake = pair(Integer::equals).drawableIf(values -> number(values[0]) != 0);
    var drawn = fake.drawn(AB, choice(INTS, 3), choice(INTS, 3));
    assertTrace("relations-fresh-undrawable", related(fake, drawn));
  }

  /** A later draw made to follow as a value that can't be drawn is nudged on. */
  @Test
  void aFollowingDrawThatCantBeDrawnIsNudgedOn() {
    var fake =
        pair((earlier, later) -> later == earlier + 1)
            .drawableIf(values -> !values[0].equals(values[1]));
    var drawn = fake.drawn(AB, choice(INTS, 0), choice(INTS, 1));
    assertTrace("relations-following-undrawable", related(fake, drawn));
  }
}
