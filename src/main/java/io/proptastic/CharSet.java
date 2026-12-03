package io.proptastic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * A set of code points, as sorted ranges that neither overlap nor touch, never holding a surrogate:
 * a character class, or what {@code .} or a shorthand stands for.
 */
final class CharSet {
  static final CharSet NONE = new CharSet(new int[0]);

  private static final int SURROGATE_LOW = Character.MIN_SURROGATE;
  private static final int SURROGATE_HIGH = Character.MAX_SURROGATE;

  /** Everything {@code .} matches: every code point but the line ends Java's regex knows. */
  static final CharSet ANY_BUT_LINE_ENDS =
      of('\n').union(of('\r')).union(of(0x85)).union(range(0x2028, 0x2029)).complement();

  /** From, to, from, to: inclusive ends, ascending. */
  private final int[] ends;

  private CharSet(int[] ends) {
    this.ends = ends;
  }

  static CharSet of(int point) {
    return range(point, point);
  }

  /** {@code from} to {@code to}, both included, less any surrogates. */
  static CharSet range(int from, int to) {
    if (from > to) {
      throw new IllegalArgumentException(
          "matching() needs a range in order, not " + from + "-" + to);
    }
    var whole = new CharSet(new int[] {from, to});
    return whole.minusSurrogates();
  }

  /** {@code \d}, {@code \w}, {@code \s} as Java reads them, and their capitals, the complements. */
  static CharSet shorthand(int letter) {
    var set =
        switch (Character.toLowerCase(letter)) {
          case 'd' -> range('0', '9');
          case 'w' -> range('a', 'z').union(range('A', 'Z')).union(range('0', '9')).union(of('_'));
          case 's' -> range('\t', '\r').union(of(' '));
          default -> throw new IllegalArgumentException("no shorthand \\" + (char) letter);
        };
    return Character.isUpperCase(letter) ? set.complement() : set;
  }

  CharSet union(CharSet other) {
    var pairs = new ArrayList<int[]>();
    for (var set : List.of(this, other)) {
      for (int i = 0; i < set.ends.length; i += 2) {
        pairs.add(new int[] {set.ends[i], set.ends[i + 1]});
      }
    }
    pairs.sort(Comparator.comparingInt(pair -> pair[0]));
    return new CharSet(merged(pairs));
  }

  private static int[] merged(List<int[]> sorted) {
    var out = new ArrayList<int[]>();
    for (var pair : sorted) {
      var last = out.isEmpty() ? null : out.get(out.size() - 1);
      if (last != null && pair[0] <= last[1] + 1) {
        last[1] = Math.max(last[1], pair[1]);
      } else {
        out.add(pair.clone());
      }
    }
    return out.stream().flatMapToInt(Arrays::stream).toArray();
  }

  /** Every code point this set doesn't hold, surrogates aside. */
  CharSet complement() {
    var out = new ArrayList<Integer>();
    int next = 0;
    for (int i = 0; i < ends.length; i += 2) {
      if (ends[i] > next) {
        out.add(next);
        out.add(ends[i] - 1);
      }
      next = ends[i + 1] + 1;
    }
    if (next <= Character.MAX_CODE_POINT) {
      out.add(next);
      out.add(Character.MAX_CODE_POINT);
    }
    return new CharSet(out.stream().mapToInt(Integer::intValue).toArray()).minusSurrogates();
  }

  private CharSet minusSurrogates() {
    var out = new ArrayList<Integer>();
    for (int i = 0; i < ends.length; i += 2) {
      keep(out, ends[i], Math.min(ends[i + 1], SURROGATE_LOW - 1));
      keep(out, Math.max(ends[i], SURROGATE_HIGH + 1), ends[i + 1]);
    }
    return new CharSet(out.stream().mapToInt(Integer::intValue).toArray());
  }

  private static void keep(List<Integer> out, int from, int to) {
    if (from <= to) {
      out.add(from);
      out.add(to);
    }
  }

  boolean contains(int point) {
    for (int i = 0; i < ends.length; i += 2) {
      if (point >= ends[i] && point <= ends[i + 1]) {
        return true;
      }
    }
    return false;
  }

  /** How many code points it holds. */
  long size() {
    long size = 0;
    for (int i = 0; i < ends.length; i += 2) {
      size += ends[i + 1] - ends[i] + 1L;
    }
    return size;
  }

  /** The {@code index}th code point, in ascending order. */
  int at(long index) {
    long left = index;
    for (int i = 0; i < ends.length; i += 2) {
      long width = ends[i + 1] - ends[i] + 1L;
      if (left < width) {
        return (int) (ends[i] + left);
      }
      left -= width;
    }
    throw new IndexOutOfBoundsException(index);
  }

  /** Each code point, ascending; only for a small set. */
  int[] points() {
    var out = new int[Math.toIntExact(size())];
    for (int i = 0; i < out.length; i++) {
      out[i] = at(i);
    }
    return out;
  }
}
