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

  /** Each different number of {@code kind} in {@code best} but 0, the lowest first. */
  private static List<Long> alike(TypedChoices best, Kind kind, int parities) {
    return IntStream.range(0, best.size())
        .filter(at -> best.value(at) != 0 && kind(best, at, parities).equals(kind))
        .mapToObj(best::value)
        .distinct()
        .sorted(Long::compareUnsigned)
        .toList();
  }

  /** The rank of the number at {@code at}: 0 and a flag stay as they are. */
  private static long rank(TypedChoices best, int at, int parities, Map<Kind, List<Long>> kinds) {
    long value = best.value(at);
    if (value == 0 || best.bound(at) == 1) {
      return value;
    }
    var kind = kind(best, at, parities);
    long below = Collections.binarySearch(kinds.get(kind), value, Long::compareUnsigned);
    // the lowest odd number is 1; the lowest even one, and of both together, is as many as parities
    return below * parities + (kind.parity() == 1 ? 1 : parities);
  }
}
