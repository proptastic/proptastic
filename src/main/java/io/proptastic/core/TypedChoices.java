package io.proptastic.core;

import io.proptastic.Internal;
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
@Internal
public final class TypedChoices {
  private static final int[] NO_DAYS = {};

  private static final TypedChoices EMPTY = new TypedChoices(new long[0], new long[0]);

  private final long[] values;
  private final long[] bounds;

  /** The same values drawn with no edge, each by its domain's plain path; null where none was. */
  private final @Nullable TypedChoices plain;

  /** The same values, each a plain path drew that is an edge drawn as that edge; null if none. */
  private final @Nullable TypedChoices asEdges;

  /** How each choice's domain turns a value into it, null where none said; null if none did. */
  private final @Nullable Encoding @Nullable [] encodings;

  /** Where each draw that read these choices starts and ends (decision 108); none if unknown. */
  private final Spans spans;

  /** Where each day drawn from its place is, a time on it drawn next, in order; none if unknown. */
  private final int[] days;

  /**
   * How a domain turns one of its values into the choice that draws it, so fuzz can put a value the
   * code compared with into a choice as that value: an int's 1000 is choice 1999, as its choices go
   * 0, 1, -1, 2…
   */
  @Internal
  public interface Encoding {
    /** The choice that draws {@code value}, or null where none does. */
    @Nullable Long choiceOf(long value);

    /** Which others this choice's number trades an amount with, or null where it trades none. */
    @Nullable Amount amount();
  }

  /**
   * Which others a whole number from 0 up trades an amount with: those of its type whose domain has
   * the same most, though their bounds differ, as 1 to the most and 0 to the most do.
   */
  @Internal
  public record Amount(@Nullable Class<?> type, long most) {}

  private TypedChoices(long[] values, long[] bounds) {
    this.values = values;
    this.bounds = bounds;
    this.plain = null;
    this.asEdges = null;
    this.encodings = null;
    this.spans = Spans.none();
    this.days = NO_DAYS;
  }

  /** {@code base}'s choices, with these other forms of them. */
  private TypedChoices(
      TypedChoices base, @Nullable TypedChoices plain, @Nullable TypedChoices asEdges) {
    this.values = base.values;
    this.bounds = base.bounds;
    this.plain = plain;
    this.asEdges = asEdges;
    this.encodings = base.encodings;
    this.spans = base.spans;
    this.days = base.days;
  }

  /** {@code base}'s choices and forms, with these encodings. */
  private TypedChoices(TypedChoices base, @Nullable Encoding @Nullable [] encodings) {
    this.values = base.values;
    this.bounds = base.bounds;
    this.plain = base.plain;
    this.asEdges = base.asEdges;
    this.encodings = encodings;
    this.spans = base.spans;
    this.days = base.days;
  }

  /** {@code base}'s choices, forms and encodings, with these spans. */
  private TypedChoices(TypedChoices base, Spans spans) {
    this.values = base.values;
    this.bounds = base.bounds;
    this.plain = base.plain;
    this.asEdges = base.asEdges;
    this.encodings = base.encodings;
    this.spans = spans;
    this.days = base.days;
  }

  /** {@code base}'s choices, forms, encodings and spans, with these days. */
  private TypedChoices(TypedChoices base, int[] days) {
    this.values = base.values;
    this.bounds = base.bounds;
    this.plain = base.plain;
    this.asEdges = base.asEdges;
    this.encodings = base.encodings;
    this.spans = base.spans;
    this.days = days;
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

  /** No choices at all, as a property that draws nothing makes. */
  public static TypedChoices empty() {
    return EMPTY;
  }

  /** How many choices there are. */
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

  /** Each choice, unsigned, in the order drawn: a copy. */
  public long[] values() {
    return values.clone();
  }

  /** The bound each choice was drawn under, unsigned, {@code -1} where it isn't known: a copy. */
  public long[] bounds() {
    return bounds.clone();
  }

  /**
   * These choices, knowing {@code plain}, the choices that draw the same values with no edge, and
   * {@code asEdges}, those that draw each edge a plain path drew as that edge; either null where
   * there are none. Not part of what the files keep, nor of {@link #equals}.
   */
  public TypedChoices withForms(@Nullable TypedChoices plain, @Nullable TypedChoices asEdges) {
    return new TypedChoices(this, plain, asEdges);
  }

  /**
   * These choices, knowing {@code spans}, where each draw that read them starts and ends. Not part
   * of what the files keep, nor of {@link #equals}: a replay works them out again.
   */
  public TypedChoices withSpans(Spans spans) {
    return new TypedChoices(this, spans);
  }

  /** Where each draw that read these choices starts and ends; none where that isn't known. */
  public Spans spans() {
    return spans;
  }

  /**
   * These choices, knowing {@code days}, where each day drawn from its place is, a time on it drawn
   * next. Not part of what the files keep, nor of {@link #equals}: a replay works them out again.
   */
  TypedChoices withDays(int[] days) {
    return new TypedChoices(this, days);
  }

  /** Where each day drawn from its place is, a time on it next; none where that isn't known. */
  public int[] days() {
    return days.clone();
  }

  /**
   * These choices, knowing how each one's domain turns a value into it, null where it didn't say:
   * for fuzz's dictionary. Not part of what the files keep, nor of {@link #equals}.
   */
  public TypedChoices withEncodings(@Nullable Encoding[] encodings) {
    if (encodings.length != values.length) {
      throw new IllegalArgumentException(
          values.length + " values but " + encodings.length + " encodings");
    }
    return new TypedChoices(this, encodings.clone());
  }

  /** These choices and their forms, without encodings: for what keeps many and searches none. */
  public TypedChoices unencoded() {
    return encodings == null ? this : new TypedChoices(this, (Encoding[]) null);
  }

  /** How the choice at {@code index}'s domain turns a value into it; null where it didn't say. */
  public @Nullable Encoding encoding(int index) {
    return encodings == null ? null : encodings[index];
  }

  /** Whether an amount can move from the choice at {@code first} to the one at {@code next}. */
  boolean shareAmounts(int first, int next) {
    if (bounds[first] == bounds[next]) {
      return true;
    }
    var amount = amount(first);
    return amount != null && amount.equals(amount(next));
  }

  private @Nullable Amount amount(int index) {
    var encoding = encoding(index);
    return encoding == null ? null : encoding.amount();
  }

  /** The choices from {@code from} up to {@code to}, each with its bound and encoding. */
  public TypedChoices slice(int from, int to) {
    var slice =
        new TypedChoices(
            Arrays.copyOfRange(values, from, to), Arrays.copyOfRange(bounds, from, to));
    return encodings == null
        ? slice
        : new TypedChoices(slice, Arrays.copyOfRange(encodings, from, to));
  }

  /** These choices with the one at {@code index} changed to {@code value}, its bound as it was. */
  public TypedChoices with(int index, long value) {
    var changed = values.clone();
    changed[index] = value;
    var out = new TypedChoices(changed, bounds);
    return encodings == null ? out : new TypedChoices(out, encodings);
  }

  /** {@code parts}' choices one after another, each with its bound and encoding. */
  public static TypedChoices joined(TypedChoices... parts) {
    int size = Arrays.stream(parts).mapToInt(TypedChoices::size).sum();
    var values = new long[size];
    var bounds = new long[size];
    var encodings = new @Nullable Encoding[size];
    int at = 0;
    for (var part : parts) {
      System.arraycopy(part.values, 0, values, at, part.size());
      System.arraycopy(part.bounds, 0, bounds, at, part.size());
      if (part.encodings != null) {
        System.arraycopy(part.encodings, 0, encodings, at, part.size());
      }
      at += part.size();
    }
    return new TypedChoices(new TypedChoices(values, bounds), encodings);
  }

  /**
   * The choices that draw the same values as these, each edge a plain path drew drawn as that edge
   * instead, so shrinking can go on among the edges; null where none was.
   */
  public @Nullable TypedChoices asEdges() {
    return asEdges;
  }

  /**
   * The choices that draw the same values as these with no edge, each by its domain's plain path,
   * where a draw found an edge that path also draws; these, where none did.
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
        .mapToObj(index ->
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
