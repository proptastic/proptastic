package io.proptastic.core;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * A choice sequence with each choice's type, the bound it was drawn under: {@code 1/1 124/255 0/1}.
 * It is the one form a sequence takes from a try to the shrinker, a saved counterexample and a
 * corpus entry, so none of them carries bare numbers whose meaning was lost on the way.
 *
 * <p>A bound of -1 (every unsigned long) is also what a choice written without one reads as, and
 * what {@link #untyped} gives: any value fits it.
 */
public final class TypedChoices {
  private static final TypedChoices EMPTY = new TypedChoices(new long[0], new long[0]);

  private final long[] values;
  private final long[] bounds;

  private TypedChoices(long[] values, long[] bounds) {
    this.values = values;
    this.bounds = bounds;
  }

  /** Each value with the bound at the same place; the arrays are copied. */
  public static TypedChoices of(long[] values, long[] bounds) {
    if (values.length != bounds.length) {
      throw new IllegalArgumentException(
          values.length + " values but " + bounds.length + " bounds");
    }
    return new TypedChoices(values.clone(), bounds.clone());
  }

  /** Values whose bounds aren't known, as a test writes them by hand: each fits any bound. */
  public static TypedChoices untyped(long... values) {
    var bounds = new long[values.length];
    Arrays.fill(bounds, -1L);
    return new TypedChoices(values.clone(), bounds);
  }

  public static TypedChoices empty() {
    return EMPTY;
  }

  public int size() {
    return values.length;
  }

  /** The choice at {@code index}, unsigned. */
  public long value(int index) {
    return values[index];
  }

  /** The bound the choice at {@code index} was drawn under, unsigned. */
  public long bound(int index) {
    return bounds[index];
  }

  public long[] values() {
    return values.clone();
  }

  public long[] bounds() {
    return bounds.clone();
  }

  /** As the files write it: {@code 1/1 124/255 0/1}. */
  public String text() {
    return IntStream.range(0, values.length)
        .mapToObj(
            index ->
                Long.toUnsignedString(values[index]) + "/" + Long.toUnsignedString(bounds[index]))
        .collect(Collectors.joining(" "));
  }

  /** Reads {@link #text}; a choice written without its bound gets -1, any value. */
  public static TypedChoices parse(String said) {
    var stripped = said.strip();
    var parts = stripped.isEmpty() ? new String[0] : stripped.split(" ");
    var values = new long[parts.length];
    var bounds = new long[parts.length];
    for (int i = 0; i < parts.length; i++) {
      var typed = parts[i].split("/", 2);
      values[i] = Long.parseUnsignedLong(typed[0]);
      bounds[i] = typed.length == 2 ? Long.parseUnsignedLong(typed[1]) : -1L;
    }
    return new TypedChoices(values, bounds);
  }

  /** Shortlex on the values: fewer choices, then the first that differs is lower. */
  public boolean smallerThan(TypedChoices other) {
    return shortlex(other) < 0;
  }

  /** Fewer choices first, then the lower value at the first place they differ. */
  public int shortlex(TypedChoices other) {
    if (values.length != other.values.length) {
      return Integer.compare(values.length, other.values.length);
    }
    return Arrays.compareUnsigned(values, other.values);
  }

  @Override
  public boolean equals(@Nullable Object other) {
    return other instanceof TypedChoices typed
        && Arrays.equals(values, typed.values)
        && Arrays.equals(bounds, typed.bounds);
  }

  @Override
  public int hashCode() {
    return 31 * Arrays.hashCode(values) + Arrays.hashCode(bounds);
  }

  @Override
  public String toString() {
    return text();
  }
}
