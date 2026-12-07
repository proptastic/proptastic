package io.proptastic;

import io.proptastic.core.Plain;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A comparator's laws over three values (decision 150): {@code reflexive}, {@code antisymmetric}
 * and {@code transitive} fail the property; {@code consistent with equals} only warns, once a run,
 * as {@code Comparator} only recommends it and {@code BigDecimal}'s own order breaks it.
 */
final class OrderLaws<T> {
  private final Comparator<? super T> comparator;

  /** Whether this run has warned of an order inconsistent with equals: it warns once. */
  private final AtomicBoolean warned = new AtomicBoolean();

  OrderLaws(Comparator<? super T> comparator) {
    this.comparator = Objects.requireNonNull(comparator);
  }

  /** The names the values are shown by, in order. */
  private static final String[] NAMES = {"a", "b", "c"};

  /** Each pair of the three, by place: a and b, b and c, a and c. */
  private static final int[][] PAIRS = {{0, 1}, {1, 2}, {0, 2}};

  /** The laws over a try's three values, {@code a}, {@code b} and {@code c}. */
  void check(T first, T second, T third) {
    if (comparator.compare(first, first) != 0) {
      throw Laws.broken(
          "reflexive", "compare(a, a) is " + comparator.compare(first, first) + ", not 0");
    }
    var values = Arrays.asList(first, second, third);
    antisymmetric(values);
    transitive(first, second, third);
    consistent(values);
  }

  /** Each pair compared both ways gives opposite signs, or 0 both ways. */
  private void antisymmetric(List<T> values) {
    for (var pair : PAIRS) {
      T one = values.get(pair[0]);
      T other = values.get(pair[1]);
      int forth = Integer.signum(comparator.compare(one, other));
      int back = Integer.signum(comparator.compare(other, one));
      if (forth != -back) {
        throw Laws.broken(
            "antisymmetric",
            Plain.format(
                "compare(%s, %s) is %d and compare(%s, %s) is %d",
                NAMES[pair[0]],
                NAMES[pair[1]],
                comparator.compare(one, other),
                NAMES[pair[1]],
                NAMES[pair[0]],
                comparator.compare(other, one)));
      }
    }
  }

  /**
   * {@code a} before {@code b} and {@code b} before {@code c} puts {@code a} before {@code c}, and
   * either way round; {@code a} level with {@code b} puts them the same way from {@code c}.
   */
  private void transitive(T first, T second, T third) {
    int ab = Integer.signum(comparator.compare(first, second));
    int bc = Integer.signum(comparator.compare(second, third));
    int ac = Integer.signum(comparator.compare(first, third));
    if (ab != 0 && ab == bc && ac != ab) {
      throw Laws.broken(
          "transitive",
          Plain.format(
              "compare(a, b) is %s and compare(b, c) is %s, but compare(a, c) is %s",
              word(ab), word(bc), word(ac)));
    }
    if (ab == 0 && ac != bc) {
      throw Laws.broken(
          "transitive",
          Plain.format(
              "compare(a, b) is 0, but compare(a, c) is %s and compare(b, c) is %s",
              word(ac), word(bc)));
    }
  }

  private static String word(int sign) {
    return sign < 0 ? "negative" : sign > 0 ? "positive" : "0";
  }

  /**
   * Warns, once a run, of a pair that compares as 0 exactly when it isn't equal, or the reverse.
   */
  private void consistent(List<T> values) {
    for (var pair : PAIRS) {
      T one = values.get(pair[0]);
      T other = values.get(pair[1]);
      boolean level = comparator.compare(one, other) == 0;
      if (level != one.equals(other) && !warned.getAndSet(true)) {
        System.err.println(
            Plain.format(
                "! consistent with equals: compare(%s, %s) is %s, but %s.equals(%s) is %s, with %s"
                    + " = %s and %s = %s: a TreeSet or TreeMap ordered so %s",
                NAMES[pair[0]],
                NAMES[pair[1]],
                level ? "0" : "not 0",
                NAMES[pair[0]],
                NAMES[pair[1]],
                one.equals(other),
                NAMES[pair[0]],
                Laws.shown(one),
                NAMES[pair[1]],
                Laws.shown(other),
                level ? "keeps only one of them" : "keeps both as different"));
      }
    }
  }
}
