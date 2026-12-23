package io.proptastic.core;

import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/**
 * A recursive value's shape changed and its branches kept, tried once nothing else makes progress:
 * a balanced tree one level lower, say, takes other branches to stay balanced, and every choice
 * after the height belongs to another draw. So each candidate is replayed by {@link Branches}.
 */
final class Reshape extends Stage {
  /** The most candidates it looks at before it gives up, as a large tree has very many. */
  private static final int MOST = 1500;

  /** One past the highest value a later number is set to, along with a change of shape. */
  private static final int VALUES = 7;

  private Reshape(Shrinker.Test test, TypedChoices start, int budget) {
    super(test, start, budget);
  }

  /** Whether {@code choices} drew a recursive value, so has branches. */
  static boolean applies(TypedChoices choices) {
    var spans = choices.spans();
    return IntStream.range(0, spans.size())
        .anyMatch(span -> spans.label(span) == Spans.Label.BRANCH);
  }

  /**
   * The first simpler failure from {@code start}, which fails, that a change of shape gives, or
   * {@code start}, within {@code budget} runs of {@code test}.
   */
  static Shrinker.Result reshaped(TypedChoices start, Shrinker.Test test, int budget) {
    var reshape = new Reshape(test, start, budget);
    if (applies(start)) {
      reshape.firstTree(candidates(Branches.of(start)).limit(MOST));
    }
    return reshape.found();
  }

  /**
   * Each shape alone, then with one number outside the tree set to a small value, as the key a
   * failure deletes has to be one the new tree has.
   */
  private static Stream<Branches> candidates(Branches start) {
    var alone = shapes(start);
    var with =
        LongStream.range(0, VALUES)
            .boxed()
            .flatMap(value ->
                shapes(start)
                    .flatMap(shape ->
                        shape
                            .numbers(Branches.TOP)
                            .filter(at -> at > 0)
                            .mapToObj(at -> shape.with(Branches.TOP, at, was -> value))));
    // each is made only once the ones before it have run
    return Stream.concat(alone, with);
  }

  /** Each number outside the tree one lower, as its height is, then none; each with each change. */
  private static Stream<Branches> shapes(Branches start) {
    var own = start.parts().get(Branches.TOP).own();
    var lowered =
        start
            .numbers(Branches.TOP)
            .filter(at -> own.value(at) != 0)
            .mapToObj(at -> start.with(Branches.TOP, at, value -> value - 1));
    return Stream.concat(lowered, Stream.of(start)).flatMap(Reshape::changed);
  }

  /** {@code shape} as it is, then each branch's flag turned, cut short, or its number lowered. */
  private static Stream<Branches> changed(Branches shape) {
    return Stream.of(
            Stream.of(shape),
            branches(shape).flatMap(branch -> turned(shape, branch)),
            branches(shape)
                .flatMap(outer ->
                    shape.inside(outer).stream().map(inner -> shape.replaced(outer, inner))),
            branches(shape).flatMap(branch -> lowered(shape, branch)))
        .flatMap(each -> each);
  }

  /**
   * {@code shape} with the first number of {@code branch} one lower: a key the failure looks for
   * and the branch that has it go down together, each lowered alone passing.
   */
  private static Stream<Branches> lowered(Branches shape, int branch) {
    var own = shape.parts().get(branch).own();
    return shape
        .numbers(branch)
        .limit(1)
        .filter(at -> own.value(at) != 0)
        .mapToObj(at -> shape.with(branch, at, value -> value - 1));
  }

  private static Stream<Integer> branches(Branches shape) {
    return IntStream.range(1, shape.parts().size()).boxed();
  }

  /**
   * {@code shape} with the first flag of {@code branch} turned: raised, it's tried again with the
   * first number of the branch around it one higher, which makes room for what the flag adds.
   */
  private static Stream<Branches> turned(Branches shape, int branch) {
    var own = shape.parts().get(branch).own();
    return IntStream.range(0, own.size())
        .filter(at -> shape.flag(branch, at))
        .limit(1)
        .boxed()
        .flatMap(at -> {
          var turned = shape.with(branch, at, value -> 1 - value);
          int outer = shape.outer(branch);
          var roomier =
              shape
                  .numbers(outer)
                  .filter(number -> own.value(at) == 0 && outer != Branches.TOP)
                  .limit(1)
                  .mapToObj(number -> turned.with(outer, number, value -> value + 1));
          return Stream.concat(Stream.of(turned), roomier);
        });
  }
}
