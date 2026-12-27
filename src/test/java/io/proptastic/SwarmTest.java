package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Choices;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * A quarter of the runs leave some steps out, so a buffer only {@code put} fills comes to be full
 * (decision 222).
 */
class SwarmTest {
  private static final List<String> NAMES = List.of("put", "take", "peek", "size", "clear");

  /** A source at random from {@code seed}, its run of steps started. */
  private static Source started(long seed) {
    var source = new Source(Choices.random(new SplittableRandom(seed)));
    source.swarm().start();
    return source;
  }

  /** The steps, of {@code count}, that a run of 200 from {@code seed} picks. */
  private static Set<Integer> picked(long seed, int count) {
    var source = started(seed);
    var picked = new HashSet<Integer>();
    for (int step = 0; step < 200; step++) {
      picked.add(source.swarm().step(count));
    }
    return picked;
  }

  @Test
  void threeRunsInFourKeepEveryStep() {
    long whole = IntStream.range(0, 2_000).filter(seed -> picked(seed, 6).size() == 6).count();
    // three quarters, and the 1 in 64 of the rest whose coins all fell one way
    assertThat(whole).isBetween(1_440L, 1_580L);
  }

  @Test
  void theFourthKeepsEachAsACoinFallsAndOneAtLeast() {
    var sets = new HashSet<Set<Integer>>();
    var alones = new int[3];
    for (int seed = 0; seed < 4_000; seed++) {
      var picked = picked(seed, 3);
      sets.add(picked);
      if (picked.size() == 1) {
        alones[picked.iterator().next()]++;
      }
    }
    assertThat(sets).as("every set of steps but none").hasSize(7);
    // of 8 falls, three keep one step, and the one that keeps none is given one: half the quarter
    assertThat(IntStream.of(alones).sum()).isBetween(420, 580);
    // as often one as another
    assertThat(alones)
        .satisfies(each -> {
          for (int alone : each) {
            assertThat(alone).isBetween(135, 200);
          }
        });
  }

  @Test
  void noStepIsPickedMoreForWhereItIsDeclared() {
    var times = new int[12];
    for (int seed = 0; seed < 12_000; seed++) {
      var source = started(seed);
      for (int step = 0; step < 8; step++) {
        times[source.swarm().step(12)]++;
      }
    }
    assertThat(times)
        .satisfies(each -> {
          for (int at : each) {
            assertThat(at).isBetween(7_500, 8_500);
          }
        });
  }

  @Test
  void aRunReplaysWhateverItLeftOut() {
    for (int seed = 0; seed < 200; seed++) {
      var choices = Choices.random(new SplittableRandom(seed));
      var drawn = steps(new Source(choices));
      assertThat(steps(new Source(Choices.replay(choices.drawn())))).isEqualTo(drawn);
    }
  }

  private static List<Integer> steps(Source source) {
    source.swarm().start();
    return IntStream.range(0, 20).mapToObj(step -> source.swarm().step(5)).toList();
  }

  /** A pick among cases that weigh 1, 4 and 1: 0, 1 to 4, and 5. */
  private static long pick(Source source) {
    return source.swarm().pick(3, 6, at -> at == 1 ? 4 : 1);
  }

  @Test
  void aStepGivenAsAValuePicksAmongTheCasesKeptByTheirWeights() {
    int alone = 0;
    int middle = 0;
    for (int seed = 0; seed < 2_000; seed++) {
      var source = started(seed);
      int middles = 0;
      for (int step = 0; step < 100; step++) {
        source.swarm().stepIsNext(3);
        long pick = pick(source);
        assertThat(pick).isBetween(0L, 5L);
        middles += pick >= 1 && pick <= 4 ? 1 : 0;
      }
      if (middles == 0 || middles == 100) {
        alone++;
      } else {
        middle += middles;
      }
    }
    // the middle case alone, or left out: 2 and 3 of 8 falls, and the fall that keeps none, in
    // a quarter of the runs
    assertThat(alone).isBetween(280, 410);
    // with others, 4 in 6 of its picks, or 4 in 5 beside one of them
    assertThat(middle / (100.0 * (2_000 - alone))).isBetween(0.66, 0.72);
  }

  /** How many of 200 seeds {@code pick} picks fewer than {@code all} cases from. */
  private static long narrowed(int all, ToIntFunction<Source> pick) {
    return IntStream.range(0, 200)
        .filter(seed -> {
          var source = started(seed);
          return IntStream.range(0, 200).map(step -> pick.applyAsInt(source)).distinct().count()
              < all;
        })
        .count();
  }

  @Test
  void onlyAStepsFirstPickAmongCasesLeavesAnyOut() {
    assertThat(
            narrowed(
                2,
                source -> {
                  source.swarm().stepIsNext(2);
                  source.swarm().pick(2, 2, at -> 1);
                  return (int) source.swarm().pick(2, 2, at -> 1);
                }))
        .isZero();
  }

  @Test
  void aStepOfOneCaseLeavesNoneOfWhatItHoldsOut() {
    assertThat(
            narrowed(
                2,
                source -> {
                  source.swarm().stepIsNext(1);
                  return (int) source.swarm().pick(2, 2, at -> 1);
                }))
        .isZero();
  }

  @Test
  void aPickOfOneCaseIsntTheSteps() {
    assertThat(
            narrowed(
                2,
                source -> {
                  source.swarm().stepIsNext(2);
                  source.swarm().pick(1, 1, at -> 1);
                  return (int) source.swarm().pick(2, 2, at -> 1);
                }))
        .isPositive();
  }

  @Test
  void aNamedStepsArgumentsAreDrawnFromAll() {
    var script =
        Proptastic.steps(() -> new int[1])
            .step("put", elements(0, 1), (held, item) -> {})
            .step("take", held -> {})
            .script();
    for (int seed = 0; seed < 200; seed++) {
      var source = started(seed);
      var items =
          IntStream.range(0, 200)
              .mapToObj(step -> script.draw(source))
              .filter(step -> step.kind() == 0)
              .map(Script.Drawn::arguments)
              .distinct()
              .toList();
      assertThat(items.size()).as("seed %d", seed).isIn(0, 2);
    }
  }

  @Test
  void aPartKeptIsPickedByItsOwnWeight() {
    var one = elements("one");
    var step = oneOf(weighted(4, one), weighted(4, elements("two")), elements("three"));
    long threes = 0;
    int runs = 0;
    for (int seed = 0; seed < 4_000; seed++) {
      var source = started(seed);
      var drawn = new ArrayList<String>();
      for (int at = 0; at < 100; at++) {
        source.swarm().stepIsNext(3);
        drawn.add(step.drawFrom(source));
      }
      if (new HashSet<>(drawn).equals(Set.of("two", "three"))) {
        runs++;
        threes += drawn.stream().filter("three"::equals).count();
      }
    }
    // one weighs 4 and three 1: a fifth of what a run of the two takes
    assertThat(threes / (100.0 * runs)).isBetween(0.17, 0.23);
  }

  @Test
  void aPickIsRecordedByItsPlaceAmongThemAll() {
    for (int seed = 0; seed < 200; seed++) {
      var choices = Choices.random(new SplittableRandom(seed));
      var source = new Source(choices);
      source.swarm().start();
      long step = source.swarm().step(5);
      source.swarm().stepIsNext(3);
      long part = pick(source);
      assertThat(choices.drawn().toString()).isEqualTo(step + "/4 " + part + "/5");
    }
  }

  @Test
  void casesThatChangeFromStepToStepArePickedFromAll() {
    for (int seed = 0; seed < 200; seed++) {
      var source = started(seed);
      source.swarm().stepIsNext(2);
      source.swarm().pick(2, 2, at -> 1);
      var picks = new HashSet<Long>();
      for (int step = 0; step < 200; step++) {
        source.swarm().stepIsNext(3);
        picks.add(source.swarm().pick(3, 3, at -> 1));
      }
      assertThat(picks).as("seed %d", seed).hasSize(3);
    }
  }

  @Test
  void casesTooHeavyToCountArePickedFromAll() {
    assertThat(
            narrowed(
                2,
                source -> {
                  source.swarm().stepIsNext(2);
                  long heavy = (1L << 32) + 1;
                  return source.swarm().pick(2, 2 * heavy, at -> heavy) < heavy ? 0 : 1;
                }))
        .isZero();
  }

  @Test
  void casesAsHeavyAsCanBeCountedAreLeftOut() {
    assertThat(
            narrowed(
                2,
                source -> {
                  source.swarm().stepIsNext(2);
                  long most = Integer.MAX_VALUE;
                  return source.swarm().pick(2, 2 * most, at -> most) < most ? 0 : 1;
                }))
        .isPositive();
  }

  /** What a step does to the buffer: 0 puts, 1 takes, 4 clears; it breaks at 9 held. */
  private static boolean overflows(List<Integer> steps) {
    int held = 0;
    for (int step : steps) {
      held = step == 0 ? held + 1 : step == 1 ? Math.max(held - 1, 0) : step == 4 ? 0 : held;
      if (held > 8) {
        return true;
      }
    }
    return false;
  }

  /**
   * Whether each of 20 seeds draws a run that fills the buffer in the 2,500 tries five steps make:
   * with every step in every run, one comes up about once in 20,000.
   */
  private static boolean fills(Steps<int[]> steps, Function<Script.Drawn, Integer> step) {
    var runs = steps.script().runs();
    Predicate<Source> full =
        source -> overflows(runs.drawFrom(source).steps().stream().map(step).toList());
    return IntStream.range(0, 20)
        .allMatch(seed ->
            IntStream.range(0, 2_500)
                .mapToObj(run -> new SplittableRandom(seed * 10_000L + run))
                .anyMatch(random -> full.test(new Source(Choices.random(random)))));
  }

  @Test
  void namedStepsFillABuffer() {
    var steps = Proptastic.steps(() -> new int[1]);
    for (var name : NAMES) {
      steps = steps.step(name, buffer -> {});
    }
    assertThat(fills(steps, Script.Drawn::kind)).isTrue();
  }

  enum Kind {
    PUT,
    TAKE,
    PEEK,
    SIZE,
    CLEAR
  }

  sealed interface Command permits Put, Take, Peek, Size, Clear {}

  record Put(int item) implements Command {}

  record Take() implements Command {}

  record Peek() implements Command {}

  record Size() implements Command {}

  record Clear() implements Command {}

  @Test
  void stepsGivenAsValuesFillABuffer() {
    var kinds = Proptastic.steps(() -> new int[1], any(Kind.class), (buffer, kind) -> {});
    assertThat(fills(kinds, drawn -> List.of(Kind.values()).indexOf(drawn.arguments().get(0))))
        .isTrue();
    var order = List.of(Put.class, Take.class, Peek.class, Size.class, Clear.class);
    var commands = Proptastic.steps(() -> new int[1], any(Command.class), (buffer, command) -> {});
    assertThat(fills(commands, drawn -> order.indexOf(drawn.arguments().get(0).getClass())))
        .isTrue();
  }

  @Test
  void stepsDrawnAsTheRunGoesFillABuffer() {
    var most = new ArrayList<Integer>();
    var steps = Proptastic.steps(() -> new int[1]);
    steps =
        steps.step(
            "put", fromState(buffer -> integers().atLeast(1).atMost(1)), (held, one) -> held[0]++);
    steps = steps.step("take", held -> held[0] = Math.max(held[0] - 1, 0));
    steps = steps.step("peek", held -> most.add(held[0])).step("size", held -> most.add(held[0]));
    var full = new int[1];
    steps =
        steps
            .step("clear", held -> held[0] = 0)
            .invariant(
                "counted",
                held -> {
                  full[0] = Math.max(full[0], held[0]);
                  return true;
                });
    forAll(steps).seed(0x5eed).allow("nondeterministic", "keeps the fullest").check();
    assertThat(full[0]).isGreaterThan(8);
  }
}
