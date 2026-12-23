package io.proptastic.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Every number made its rank among those of its bound, all in one step (decision 203): numbers that
 * only have to stay in order, such as the keys of a tree, go down a notch at a time when each is
 * lowered alone, as the next one is in the way.
 */
final class Renumber {
  private Renumber() {}

  /** Numbers ranked together: those of one bound, and of one parity where the two are apart. */
  private record Kind(long bound, long parity) {}

  /**
   * {@code best} with its odd and its even numbers ranked apart, which keeps each whole number's
   * sign and their order, as choices step between the signs; then ranked together. Neither where it
   * changes nothing.
   */
  static List<TypedChoices> renumbered(TypedChoices best) {
    return Stream.of(2, 1)
        .map(parities -> ranked(best, parities))
        .filter(ranked -> !ranked.equals(best))
        .toList();
  }

  private static TypedChoices ranked(TypedChoices best, int parities) {
    var values = best.values();
    var kinds = new HashMap<Kind, List<Long>>();
    for (int at = 0; at < values.length; at++) {
      kinds.computeIfAbsent(kind(best, at, parities), kind -> alike(best, kind, parities));
    }
    for (int at = 0; at < values.length; at++) {
      values[at] = rank(best, at, parities, kinds);
    }
    return TypedChoices.of(values, best.bounds());
  }

  private static Kind kind(TypedChoices best, int at, int parities) {
    return new Kind(best.bound(at), best.value(at) & (parities - 1));
  }

  /** Each different number of {@code kind} in {@code best}, the lowest first: 0 among the even. */
  private static List<Long> alike(TypedChoices best, Kind kind, int parities) {
    var those =
        IntStream.range(0, best.size())
            .filter(at -> kind(best, at, parities).equals(kind))
            .mapToObj(best::value);
    var least = kind.parity() == 0 ? Stream.of(0L) : Stream.<Long>empty();
    return Stream.concat(least, those).distinct().sorted(Long::compareUnsigned).toList();
  }

  /** The rank of the number at {@code at} among its kind: 0 stays 0, and a flag as it is. */
  private static long rank(TypedChoices best, int at, int parities, Map<Kind, List<Long>> kinds) {
    var kind = kind(best, at, parities);
    long below = Collections.binarySearch(kinds.get(kind), best.value(at), Long::compareUnsigned);
    return below * parities + kind.parity();
  }
}
