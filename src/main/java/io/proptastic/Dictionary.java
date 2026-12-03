package io.proptastic;

import io.proptastic.core.Characters;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The values a search's inputs were compared with (decision 71): the numbers and strings the
 * rewritten code's comparisons kept, newest last, at most {@value #MOST} of each. A change from it
 * puts one into an input, where it fits: a number into a choice whose bound holds it, a string's
 * characters where a string's characters start.
 */
final class Dictionary {
  static final int MOST = 256;

  private final java.util.Set<Long> numbers = new LinkedHashSet<>();
  private final java.util.Set<String> texts = new LinkedHashSet<>();

  /** Keeps what this input's comparisons kept. */
  void add(long[] compared, String[] said) {
    for (var number : compared) {
      keep(numbers, number);
    }
    for (var text : said) {
      keep(texts, text);
    }
  }

  private static <T> void keep(java.util.Set<T> set, T value) {
    set.remove(value);
    set.add(value);
    if (set.size() > MOST) {
      var oldest = set.iterator();
      oldest.next();
      oldest.remove();
    }
  }

  boolean isEmpty() {
    return numbers.isEmpty() && texts.isEmpty();
  }

  /** {@code from} with a compared number or string put in, or as it was when none fits. */
  TypedChoices into(SplittableRandom random, TypedChoices from) {
    boolean text = !texts.isEmpty() && (numbers.isEmpty() || random.nextBoolean());
    return text ? text(random, from) : number(random, from);
  }

  private TypedChoices number(SplittableRandom random, TypedChoices from) {
    var values = from.values().clone();
    var bounds = from.bounds();
    long number = pick(random, numbers);
    var fits = new ArrayList<Integer>();
    for (int at = 0; at < values.length; at++) {
      if (number >= 0 && Long.compareUnsigned(number, bounds[at]) <= 0 && bounds[at] != 1) {
        fits.add(at);
      }
    }
    if (fits.isEmpty()) {
      return from;
    }
    values[fits.get(random.nextInt(fits.size()))] = number;
    return TypedChoices.of(values, bounds);
  }

  /**
   * The string written over a string's characters from one that starts there: for each code point a
   * flag saying another follows and its place in strings' order, then a flag saying it ends.
   */
  private TypedChoices text(SplittableRandom random, TypedChoices from) {
    var bounds = from.bounds();
    var starts = new ArrayList<Integer>();
    for (int at = 0; at + 1 < bounds.length; at++) {
      if (bounds[at] == 1 && bounds[at + 1] == Characters.BOUND) {
        starts.add(at);
      }
    }
    if (starts.isEmpty()) {
      return from;
    }
    int at = starts.get(random.nextInt(starts.size()));
    var values = new ArrayList<Long>();
    var typed = new ArrayList<Long>();
    pick(random, texts)
        .codePoints()
        .forEach(
            point -> {
              values.addAll(List.of(1L, (long) StringDomain.choiceOf(point)));
              typed.addAll(List.of(1L, Characters.BOUND));
            });
    values.add(0L);
    typed.add(1L);
    return TypedChoices.of(spliced(from.values(), at, values), spliced(bounds, at, typed));
  }

  /** {@code into} up to {@code at}, then {@code segment}, then {@code into} from {@code at} on. */
  private static long[] spliced(long[] into, int at, List<Long> segment) {
    var out = Arrays.copyOf(into, into.length + segment.size());
    for (int each = 0; each < segment.size(); each++) {
      out[at + each] = segment.get(each);
    }
    System.arraycopy(into, at, out, at + segment.size(), into.length - at);
    return out;
  }

  private static <T> T pick(SplittableRandom random, java.util.Set<T> set) {
    // the newest likelier: what the input just compared with is what it's nearest to
    double newer = random.nextDouble();
    var skip = (int) (set.size() * newer * newer);
    var listed = new ArrayList<>(set);
    return listed.get(listed.size() - 1 - Math.min(skip, listed.size() - 1));
  }
}
