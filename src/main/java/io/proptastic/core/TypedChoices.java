package io.proptastic.core;

import java.util.Arrays;
import java.util.regex.Pattern;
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

  /** The same values drawn with no edge, each by its domain's plain path; null where none was. */
  private final @Nullable TypedChoices plain;

  /** The same values, each a plain path drew that is an edge drawn as that edge; null if none. */
  private final @Nullable TypedChoices asEdges;

  private TypedChoices(long[] values, long[] bounds) {
    this(values, bounds, null, null);
  }

  private TypedChoices(
      long[] values, long[] bounds, @Nullable TypedChoices plain, @Nullable TypedChoices asEdges) {
    this.values = values;
    this.bounds = bounds;
    this.plain = plain;
    this.asEdges = asEdges;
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

  /**
   * These choices, knowing {@code plain}, the choices that draw the same values with no edge, and
   * {@code asEdges}, those that draw each edge a plain path drew as that edge; either null where
   * there are none. Not part of what the files keep, nor of {@link #equals}.
   */
  public TypedChoices withForms(@Nullable TypedChoices plain, @Nullable TypedChoices asEdges) {
    return new TypedChoices(values, bounds, plain, asEdges);
  }

  /**
   * The choices that draw the same values as these, each edge a plain path drew drawn as that edge
   * instead, so shrinking can go on among the edges (decision 80); null where none was.
   */
  public @Nullable TypedChoices asEdges() {
    return asEdges;
  }

  /**
   * The choices that draw the same values as these with no edge, each by its domain's plain path,
   * where a draw found an edge that path also draws (decision 80); these, where none did.
   */
  public TypedChoices plain() {
    return plain == null ? this : plain;
  }

  /** Whether a draw found an edge its domain's plain path also draws: see {@link #plain}. */
  public boolean edged() {
    return plain != null;
  }

  /** As the files write it: {@code 1/1 124/255 0/1}. */
  public String text() {
    return IntStream.range(0, values.length)
        .mapToObj(
            index ->
                Long.toUnsignedString(values[index]) + "/" + Long.toUnsignedString(bounds[index]))
        .collect(Collectors.joining(" "));
  }

  /**
   * One choice as the files write it, a value and its bound, each a whole number in ASCII digits
   * with no sign and no leading zero; a reader also takes a value alone.
   */
  private static final Pattern CHOICE =
      Pattern.compile("(?<value>0|[1-9][0-9]*)(?:/(?<bound>0|[1-9][0-9]*))?");

  /**
   * Reads {@link #text}, exactly as the contract's grammar has it ({@code
   * counterexamples.choices}): choices separated by one space, nothing before or after, each {@code
   * value/bound} in unsigned decimal up to 18446744073709551615. A choice written without its bound
   * gets -1, any value. Anything else is refused, as no locale or leniency may change what a file
   * says.
   */
  public static TypedChoices parse(String said) {
    var parts = said.isEmpty() ? new String[0] : said.split(" ", -1);
    var values = new long[parts.length];
    var bounds = new long[parts.length];
    for (int i = 0; i < parts.length; i++) {
      var choice = CHOICE.matcher(parts[i]);
      if (!choice.matches()) {
        throw new IllegalArgumentException(
            "not a choice: \"" + parts[i] + "\" in \"" + said + "\"");
      }
      var bound = choice.group("bound");
      values[i] = Long.parseUnsignedLong(choice.group("value"));
      bounds[i] = bound == null ? -1L : Long.parseUnsignedLong(bound);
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
