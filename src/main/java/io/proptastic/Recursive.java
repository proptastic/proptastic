package io.proptastic;

import io.proptastic.core.Spans;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

/// Domains of values that hold values like themselves, each branch drawn in a span of its own, so
/// the shrinker can change the shape and keep the branches.
final class Recursive {
  /// How likely a value goes on past a leaf, at each level, the top first: less the deeper it is,
  /// so a list of branches has tens of leaves, not thousands. Past the last, there are only leaves.
  private static final double[] GOES_ON = {0.75, 0.5, 0.25, 0.125};

  /// How many branches deep a rule that never ends is stopped, with a message, rather than by the
  /// stack.
  private static final int DEEPEST = 100;

  private Recursive() {}

  static <T> Domain<T> of(Domain<T> leaf, Function<Domain<T>, ? extends Domain<T>> inner) {
    Objects.requireNonNull(leaf);
    Domain<T> level = branch("inner", leaf);
    var shape = "";
    for (int at = GOES_ON.length - 1; at >= 0; at--) {
      var goesOn = Objects.requireNonNull(inner.apply(level), "recursive()'s inner gave null");
      double chance = GOES_ON[at];
      shape = goesOn.shape();
      level =
          branch(
              "inner",
              Domain.of(
                  "", source -> source.flag(chance) ? source.draw(goesOn) : source.draw(leaf)));
    }
    return Domain.of("recursive(" + leaf.shape() + "," + shape + ")", level::drawFrom);
  }

  static <S, T> Domain<T> from(
      S top, BiFunction<S, Function<S, Domain<T>>, ? extends Domain<T>> branch) {
    Objects.requireNonNull(top);
    Objects.requireNonNull(branch);
    return Domain.of("recursive(…)", source -> new From<>(branch).at(top, 0).drawFrom(source));
  }

  /// One value being drawn, by a rule that tells each branch what it may be.
  private record From<S, T>(BiFunction<S, Function<S, Domain<T>>, ? extends Domain<T>> branch) {
    Domain<T> at(S told, int depth) {
      if (depth == DEEPEST) {
        throw new IllegalArgumentException(
            "recursive() went "
                + DEEPEST
                + " branches deep, and was told "
                + told
                + " there: draw a value with no branches once what it's told runs out");
      }
      return Proptastic.<T>domain(source ->
          source.draw(Recursive.branch("", branch.apply(told, next -> at(next, depth + 1)))));
    }
  }

  /// `domain`, drawn in a branch's span.
  private static <T> Domain<T> branch(String shape, Domain<T> domain) {
    return Domain.of(
        shape,
        source -> {
          int span = source.open(Spans.Label.BRANCH);
          T value = source.draw(domain);
          source.close(span);
          return value;
        });
  }
}
