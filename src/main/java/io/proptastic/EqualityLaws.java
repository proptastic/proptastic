package io.proptastic;

import io.proptastic.core.Plain;
import java.util.List;

/**
 * Equality's laws over three values (decision 151): {@code reflexive}, {@code symmetric}, {@code
 * transitive}, {@code hash}, equal values hashing the same, and {@code null}, {@code
 * a.equals(null)} false without throwing. Each fails the property.
 */
final class EqualityLaws {
  private EqualityLaws() {}

  private static final String[] NAMES = {"a", "b", "c"};

  private static final int[][] PAIRS = {{0, 1}, {1, 2}, {0, 2}};

  // a.equals(a) is the reflexive law, which a broken equals fails
  @SuppressWarnings("SelfEquals")
  static void check(Object a, Object b, Object c) {
    if (!a.equals(a)) {
      throw Laws.broken("reflexive", "a.equals(a) is false");
    }
    var values = List.of(a, b, c);
    symmetric(values);
    if (a.equals(b) && b.equals(c) && !a.equals(c)) {
      throw Laws.broken("transitive", "a.equals(b) and b.equals(c), but a.equals(c) is false");
    }
    hash(values);
    notNull(a);
  }

  /** Each pair equal one way is equal the other. */
  private static void symmetric(List<Object> values) {
    for (var pair : PAIRS) {
      var first = values.get(pair[0]);
      var second = values.get(pair[1]);
      if (first.equals(second) != second.equals(first)) {
        throw Laws.broken(
            "symmetric",
            Plain.format(
                "%s.equals(%s) is %s, but %s.equals(%s) is %s",
                NAMES[pair[0]],
                NAMES[pair[1]],
                first.equals(second),
                NAMES[pair[1]],
                NAMES[pair[0]],
                second.equals(first)));
      }
    }
  }

  private static void hash(List<Object> values) {
    for (var pair : PAIRS) {
      var first = values.get(pair[0]);
      var second = values.get(pair[1]);
      if (first.equals(second) && first.hashCode() != second.hashCode()) {
        throw Laws.broken(
            "hash",
            Plain.format(
                "%s.equals(%s), but %s.hashCode() is %d and %s.hashCode() is %d",
                NAMES[pair[0]],
                NAMES[pair[1]],
                NAMES[pair[0]],
                first.hashCode(),
                NAMES[pair[1]],
                second.hashCode()));
      }
    }
  }

  // equals(null) is what's checked
  @SuppressWarnings({"EqualsNull", "ObjectEqualsForPrimitives"})
  private static void notNull(Object a) {
    boolean equal;
    try {
      equal = a.equals(null);
    } catch (RuntimeException e) {
      throw Laws.broken("null", "a.equals(null) threw " + e, e);
    }
    if (equal) {
      throw Laws.broken("null", "a.equals(null) is true");
    }
  }
}
