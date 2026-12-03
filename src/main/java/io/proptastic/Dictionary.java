package io.proptastic;

import io.proptastic.core.Characters;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * The values a search's inputs were compared with (decision 71): the numbers and strings the
 * rewritten code's comparisons kept, each counted, at most {@value #MOST} of each. A change from it
 * puts one into an input, where it fits: a number into a choice whose bound holds it, a string's
 * characters where a string's characters start.
 */
final class Dictionary {
  /** The values kept at most; past it, the least compared go. */
  static final int MOST = 4_096;

  /** How many of the most compared values a change picks among. */
  static final int TOP = 16;

  private final Map<Long, Integer> numbers = new HashMap<>();
  private final Map<String, Integer> texts = new HashMap<>();

  /**
   * Counts what this input's comparisons kept. A constant the code compares with comes up input
   * after input, while the input's own side changes with it, so the most compared are worth most.
   */
  void add(long[] compared, String[] said) {
    for (var number : compared) {
      count(numbers, number);
    }
    for (var text : said) {
      count(texts, text);
    }
  }

  private static <T> void count(Map<T, Integer> counts, T value) {
    counts.merge(value, 1, Integer::sum);
    if (counts.size() > MOST) {
      counts.entrySet().stream()
          .min(Map.Entry.comparingByValue())
          .map(Map.Entry::getKey)
          .ifPresent(counts::remove);
    }
  }

  boolean isEmpty() {
    return numbers.isEmpty() && texts.isEmpty();
  }

  /** {@code from} with a compared number or string put in, or as it was when none fits. */
  TypedChoices into(SplittableRandom random, TypedChoices from) {
    if (isEmpty()) {
      return from;
    }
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

  /** One of the {@value #TOP} most compared values, each as likely. */
  private static <T> T pick(SplittableRandom random, Map<T, Integer> counts) {
    var top =
        counts.entrySet().stream()
            .sorted(Map.Entry.<T, Integer>comparingByValue().reversed())
            .limit(TOP)
            .map(Map.Entry::getKey)
            .toList();
    return top.get(random.nextInt(top.size()));
  }
}
