package io.proptastic;

import io.proptastic.core.Show;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Strings a regular expression matches in full: {@code strings().matching("[A-Z]{3}-\\d{4}")}. Each
 * alternative, repeat and character is one choice, so a counterexample shrinks as any other draw
 * does: to the first alternative, the fewest repeats, and each character to the simplest its class
 * holds, in the order {@link StringDomain} gives characters ({@code a}, then the letters, digits
 * and the rest of printable ASCII). A repeat with no most is its least and about 7 more, as a
 * string is, and at most {@value StringDomain#MAX} more.
 */
final class Matching extends Domain<String> {
  /** A class this small is drawn evenly from its characters, simplest first. */
  private static final int LISTED = 4096;

  private final String regex;
  private final Pattern pattern;
  private final Regex.Node root;

  /** Each small class's characters, simplest first, worked out once. */
  private final Map<CharSet, int[]> listed = new ConcurrentHashMap<>();

  Matching(String regex) {
    this.regex = regex;
    this.root = Regex.parse(regex);
    this.pattern = Pattern.compile(regex);
  }

  @Override
  String shape() {
    return "matching(" + regex + ")";
  }

  @Override
  String drawFrom(Source source) {
    var out = new StringBuilder();
    draw(root, source, out);
    String drawn = out.toString();
    if (!pattern.matcher(drawn).matches()) {
      throw new IllegalStateException(
          "matching() drew " + Show.quoted(drawn) + ", which " + regex + " doesn't match");
    }
    return drawn;
  }

  private void draw(Regex.Node node, Source source, StringBuilder out) {
    if (node instanceof Regex.Chars chars) {
      out.appendCodePoint(character(chars.set(), source));
    } else if (node instanceof Regex.Sequence sequence) {
      sequence.parts().forEach(part -> draw(part, source, out));
    } else if (node instanceof Regex.Either either) {
      var alternatives = either.alternatives();
      draw(alternatives.get(pick(alternatives.size(), source)), source, out);
    } else {
      repeat((Regex.Repeat) node, source, out);
    }
  }

  private static int pick(int count, Source source) {
    return (int) source.even(count - 1);
  }

  private void repeat(Regex.Repeat repeat, Source source, StringBuilder out) {
    int most = repeat.max() < 0 ? repeat.min() + StringDomain.MAX : repeat.max();
    int times = 0;
    while (times < repeat.min()
        || (times < most && source.flag(SizedDomain.more(Double.NaN, repeat.min())))) {
      draw(repeat.node(), source, out);
      times++;
    }
  }

  /**
   * A character from {@code set}: from a small set, evenly, simplest first; from a large one, the
   * first it holds at or after a character drawn as a string draws one, so {@code .} and {@code
   * [^"]} lean as strings do; from a large one that holds little of Unicode, evenly by code point.
   */
  private int character(CharSet set, Source source) {
    long size = set.size();
    if (size <= LISTED) {
      int[] points = listed.computeIfAbsent(set, Matching::simplestFirst);
      return points[pick(points.length, source)];
    }
    if (size >= Character.MAX_CODE_POINT / 2) {
      return firstFrom(set, StringDomain.choiceOf(StringDomain.codePoint(source)));
    }
    return set.at(source.choice(size - 1));
  }

  private static int[] simplestFirst(CharSet set) {
    return Arrays.stream(set.points())
        .boxed()
        .sorted(Comparator.comparingInt(StringDomain::choiceOf))
        .mapToInt(Integer::intValue)
        .toArray();
  }

  /** The first code point {@code set} holds at or after {@code place} in strings' order. */
  private static int firstFrom(CharSet set, int place) {
    for (int index = place; ; index++) {
      int point = StringDomain.pointAt(index % StringDomain.CODE_POINTS);
      if (set.contains(point)) {
        return point;
      }
    }
  }
}
