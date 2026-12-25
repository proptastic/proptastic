package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.util.Collection;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/// Whole numbers in `[min, max]` from one choice: choice 0 is the value nearest 0, then they go
/// outwards, the positive one before the negative: 0, 1, -1, 2, -2… So lowering the choice
/// simplifies the number, which is all shrinking needs.
///
/// At random, both ends are drawn often, where bugs live: the far end from 0 as every choice's
/// largest is, and the near end as often, so `integers()` draws `Integer.MAX_VALUE` about as often
/// as `Integer.MIN_VALUE`.
final class Whole {
  private final long min;
  private final long max;
  private final long origin;
  private final long span;
  private final long near;
  private final boolean upper;

  /// The near end's choice, when it isn't `origin`: drawn as often as the far end.
  private final long[] nearEnd;

  /// The choices of the numbers [#without] left out, in order: a draw's choice skips each, so none
  /// is drawn and a shrink never lands on one.
  private final long[] skipped;

  /// The type whose own value these are, `int` or `long`; null for any other use, as a date's days.
  private final @Nullable Class<?> type;

  /// Made once, as every choice [#number] draws keeps it.
  private final TypedChoices.Encoding encoding = new Own(this);

  /// How a whole-number domain's own value goes into its choice.
  private record Own(Whole whole) implements TypedChoices.Encoding {
    @Override
    public @Nullable Long choiceOf(long value) {
      return whole.indexOf(value);
    }

    @Override
    public boolean sharesAmounts(TypedChoices.Encoding other) {
      return other instanceof Own own && whole.sharesAmounts(own.whole);
    }
  }

  /// How often the near end is drawn: as often as any choice is its largest.
  private static final double NEAR_END = 1.0 / 16;

  /// Where narrowing, overflow and doubles break, in this order: each signed width's most and least
  /// and one past each, each unsigned width's most and one past it, and 2^53 and one either side,
  /// either way (decision 149).
  static final long[] WIDTHS = {
    127,
    128,
    -128,
    -129,
    255,
    256,
    32_767,
    32_768,
    -32_768,
    -32_769,
    65_535,
    65_536,
    2_147_483_647L,
    2_147_483_648L,
    -2_147_483_648L,
    -2_147_483_649L,
    4_294_967_295L,
    4_294_967_296L,
    9_007_199_254_740_991L,
    -9_007_199_254_740_991L,
    9_007_199_254_740_992L,
    -9_007_199_254_740_992L,
    9_007_199_254_740_993L,
    -9_007_199_254_740_993L
  };

  private static final long[] NONE = {};

  /// The choices of the width edges in range that aren't its ends or left out; none unless asked.
  private final long[] widths;

  Whole(long min, long max) {
    this(min, max, new long[0], null);
  }

  /// These numbers, leaning one try in 16 to the [#WIDTHS] in range that aren't their ends: for a
  /// whole-number domain's own value, of `type`, an int's or a long's (decision 149).
  Whole of(Class<?> type) {
    return new Whole(min, max, skipped, type);
  }

  private Whole(long min, long max, long[] skipped, @Nullable Class<?> type) {
    if (min > max) {
      throw new RangeDomain.Empty(min, max);
    }
    this.min = min;
    this.max = max;
    this.skipped = skipped;
    this.type = type;
    origin = Math.max(min, Math.min(0, max));
    long up = max - origin;
    long down = origin - min;
    span = up + down;
    // up and down are unsigned: from 0, down to Long.MIN_VALUE is 2^63
    near = Long.compareUnsigned(up, down) < 0 ? up : down;
    upper = Long.compareUnsigned(up, down) > 0;
    // origin + k is choice 2k - 1 and origin - k is 2k, so the near end is the last of the pairs
    // A near end left out passes to the next number in on its side, as the far end does.
    long nearChoice = upper ? 2 * near : 2 * near - 1;
    long inward = 0;
    while (inward < near && isSkipped(nearChoice)) {
      nearChoice -= 2;
      inward++;
    }
    nearEnd = inward == near ? new long[0] : new long[] {nearChoice - before(nearChoice)};
    this.widths = type == null ? new long[0] : widthChoices();
  }

  /// The choices of the width edges in range, left in, and not an end.
  private long[] widthChoices() {
    return java.util.Arrays.stream(WIDTHS)
        .filter(width -> width > min && width < max)
        .mapToObj(this::indexOf)
        .filter(java.util.Objects::nonNull)
        .mapToLong(Long::longValue)
        .toArray();
  }

  /// These numbers without `numbers`, each left out by its choice, so the rest are drawn in the
  /// same order; one outside the range is no matter. Null if none would be left.
  @Nullable Whole without(Collection<Long> numbers) {
    var choices = new TreeSet<Long>(Long::compareUnsigned);
    for (long each : skippedNumbers()) {
      choices.add(choiceOf(each));
    }
    for (long number : numbers) {
      if (number >= min && number <= max) {
        choices.add(choiceOf(number));
      }
    }
    if (!choices.isEmpty() && Long.compareUnsigned(choices.size() - 1L, span) >= 0) {
      return null;
    }
    return new Whole(min, max, choices.stream().mapToLong(Long::longValue).toArray(), type);
  }

  /// How a shape shows `numbers` left out: `.excluding(0, 7)`.
  static String shape(Collection<Long> numbers) {
    return ".excluding("
        + numbers.stream().sorted().map(String::valueOf).collect(Collectors.joining(", "))
        + ")";
  }

  private long[] skippedNumbers() {
    var numbers = new long[skipped.length];
    for (int at = 0; at < skipped.length; at++) {
      numbers[at] = at(skipped[at]);
    }
    return numbers;
  }

  long draw(Source source) {
    return at(past(source.choice(span - skipped.length, nearEnd, NEAR_END)));
  }

  /// A number drawn as [#draw] draws it, for a domain whose value it is, an int's or a long's: so a
  /// number the code compared with goes into its choice as [#indexOf] has it, not as the choice
  /// itself, 1000 as choice 1999 (decision 71).
  long number(Source source) {
    // the near end and the widths each one try in 16; with no widths, as a choice has always leant
    int slots = nearEnd.length + (widths.length > 0 ? 1 : 0);
    int pick = source.lean(slots * NEAR_END, slots);
    if (pick >= 0) {
      source.write(pick < nearEnd.length ? nearEnd[pick] : widths[source.lean(1, widths.length)]);
    }
    return at(past(source.choice(span - skipped.length, NONE, 0, encoding)));
  }

  /// The choice [#draw] and [#evenly] draw `number` from: null where it's outside the range or left
  /// out.
  @Nullable Long indexOf(long number) {
    if (number < min || number > max) {
      return null;
    }
    long choice = choiceOf(number);
    return isSkipped(choice) ? null : choice - before(choice);
  }

  /// Whether an amount taken off one of these numbers and added to one of `other`'s keeps what both
  /// mean: the same type up to the same most, and none below 0, where a choice steps between the
  /// signs. So 1 to the most and 0 to the most do, though their choices' bounds differ.
  private boolean sharesAmounts(Whole other) {
    return type != null && type == other.type && max == other.max && min >= 0 && other.min >= 0;
  }

  /// The choice `index` picks once the skipped choices are stepped over.
  private long past(long index) {
    long choice = index;
    for (long each : skipped) {
      if (Long.compareUnsigned(each, choice) > 0) {
        break;
      }
      choice++;
    }
    return choice;
  }

  private boolean isSkipped(long choice) {
    for (long each : skipped) {
      if (each == choice) {
        return true;
      }
    }
    return false;
  }

  /// How many skipped choices are below `choice`.
  private long before(long choice) {
    long count = 0;
    for (long each : skipped) {
      if (Long.compareUnsigned(each, choice) < 0) {
        count++;
      }
    }
    return count;
  }

  /// The choice that draws `number`, one in the range: [#at]'s inverse.
  private long choiceOf(long number) {
    long above = number - origin;
    long below = origin - number;
    if (number >= origin && Long.compareUnsigned(above, near) <= 0) {
      return above == 0 ? 0 : 2 * above - 1;
    }
    if (number < origin && Long.compareUnsigned(below, near) <= 0) {
      return 2 * below;
    }
    return 2 * near + ((number > origin ? above : below) - near);
  }

  /// A number drawn evenly from the range at random, in the same order, so shrinking still goes
  /// toward the origin: for a domain whose edges are its own, such as a date's calendar, where
  /// leaning to the origin would crowd the draws around it.
  long evenly(Source source) {
    return at(past(source.even(span - skipped.length)));
  }

  private long at(long choice) {
    if (Long.compareUnsigned(choice, 2 * near) <= 0) {
      if (choice == 0) {
        return origin;
      }
      return (choice & 1) == 1 ? origin + (choice >>> 1) + 1 : origin - (choice >>> 1);
    }
    long rest = choice - 2 * near;
    return upper ? origin + near + rest : origin - near - rest;
  }
}
