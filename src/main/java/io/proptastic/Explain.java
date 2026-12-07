package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Which of a shrunk counterexample's values mattered (decision 60). Each draw in turn is drawn
 * afresh, {@code PROPTASTIC_REDRAWS} times, 20 unless it says, the others held as shrinking left
 * them; a draw for which every one of those tries still fails the same way didn't matter, and the
 * failure says so: {@code fails for any: people}. The rest did. A try a filter or an assumption
 * rejects isn't counted, and fewer than half counted say nothing.
 */
final class Explain {
  private Explain() {}

  /**
   * What a check needs to run on drawn values: the draws, and the body; and how many times each
   * draw is drawn afresh.
   */
  record Property(List<Domain<?>> draws, Runner.Body body, int redraws) {
    /** The fewest counted tries that can say a draw didn't matter: half of them, rounded up. */
    int fewest() {
      return (redraws + 1) / 2;
    }
  }

  /** A property, and each draw's choices as shrinking left them. */
  private record Held(Property property, List<TypedChoices> segments) {}

  /**
   * The places of the draws that fail whatever their value, the others held at {@code shrunk}'s,
   * failing as {@code failure} did; each drawn afresh as often as the property says, from {@code
   * seed}, and none when that's never.
   */
  static List<Integer> free(Property property, TypedChoices shrunk, Class<?> failure, long seed) {
    if (property.redraws() == 0) {
      return List.of();
    }
    var held = new Held(property, segments(property.draws(), shrunk));
    var random = new SplittableRandom(seed ^ 0x9E3779B97F4A7C15L);
    var free = new ArrayList<Integer>();
    for (int place = 0; place < held.segments().size(); place++) {
      if (alwaysFails(held, place, failure, random.split())) {
        free.add(place);
      }
    }
    return free;
  }

  /** Each draw's own choices in {@code shrunk}, in order. */
  private static List<TypedChoices> segments(List<Domain<?>> draws, TypedChoices shrunk) {
    var choices = Choices.replay(shrunk);
    var source = new Source(choices);
    var segments = new ArrayList<TypedChoices>();
    int from = 0;
    for (var draw : draws) {
      source.draw(draw);
      var drawn = choices.drawn();
      int to = drawn.values().length;
      segments.add(
          TypedChoices.of(
              Arrays.copyOfRange(drawn.values(), from, to),
              Arrays.copyOfRange(drawn.bounds(), from, to)));
      from = to;
    }
    return segments;
  }

  private static boolean alwaysFails(
      Held held, int place, Class<?> failure, SplittableRandom random) {
    int counted = 0;
    for (int attempt = 0; attempt < held.property().redraws(); attempt++) {
      var values = values(held, place, random);
      if (values == null) {
        continue;
      }
      var thrown = thrown(held.property().body(), values);
      if (thrown instanceof Source.Rejected) {
        continue;
      }
      if (thrown == null || thrown.getClass() != failure) {
        return false;
      }
      counted++;
    }
    return counted >= held.property().fewest();
  }

  /** The values with the draw at {@code place} drawn afresh, or null if a filter rejected it. */
  private static Object @org.jspecify.annotations.Nullable [] values(
      Held held, int place, SplittableRandom random) {
    var draws = held.property().draws();
    var values = new Object[draws.size()];
    try {
      @org.jspecify.annotations.Nullable Source before = null;
      for (int each = 0; each < values.length; each++) {
        var choices =
            each == place
                ? Choices.random(random.split())
                : Choices.replay(held.segments().get(each));
        var source = new Source(choices);
        // a law's draw can draw the one before it again, from its choices (decision 150)
        if (before != null) {
          source.rememberAll(before);
        }
        values[each] = source.draw(draws.get(each));
        before = source;
      }
    } catch (Source.Rejected | Choices.Overrun rejected) {
      return null;
    }
    return values;
  }

  /** What the check threw on {@code values}, or null if it passed. */
  private static @org.jspecify.annotations.Nullable Throwable thrown(
      Runner.Body body, Object[] values) {
    try {
      body.run(values);
      return null;
    } catch (Throwable thrown) {
      return thrown;
    }
  }
}
