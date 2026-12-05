package io.proptastic.commands;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The one close name to a word that names nothing, as the family offers it (mutastic's {@code
 * tastic-output}): the fewest edits, a swap of two letters one edit, case ignored, within a third
 * of the word's length and at least one; a tie goes to the nearest length, then the first.
 */
final class Similar {
  private Similar() {}

  private record Candidate(int edits, int apart, int order, String name) {}

  /** The name in {@code candidates} closest to {@code word}, when one is close enough. */
  static Optional<String> closest(String word, List<String> candidates) {
    int length = length(word);
    int most = Math.max(length, 3) / 3;
    var lower = word.toLowerCase(Locale.ROOT);
    Optional<Candidate> best = Optional.empty();
    for (int order = 0; order < candidates.size(); order++) {
      var name = candidates.get(order);
      if (name.equals(word)) {
        continue;
      }
      int edits = edits(lower, name.toLowerCase(Locale.ROOT));
      var candidate = new Candidate(edits, Math.abs(length - length(name)), order, name);
      if (edits <= most && best.map(had -> BEST.compare(candidate, had) < 0).orElse(true)) {
        best = Optional.of(candidate);
      }
    }
    return best.map(Candidate::name);
  }

  private static final Comparator<Candidate> BEST =
      Comparator.comparingInt(Candidate::edits)
          .thenComparingInt(Candidate::apart)
          .thenComparingInt(Candidate::order);

  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }

  /** The edits from {@code from} to {@code to}: an insertion, a deletion, a change or a swap. */
  static int edits(String from, String to) {
    var source = from.codePoints().toArray();
    var target = to.codePoints().toArray();
    var before = new int[target.length + 1];
    var last = new int[target.length + 1];
    for (int j = 0; j <= target.length; j++) {
      last[j] = j;
    }
    for (int i = 1; i <= source.length; i++) {
      var row = new int[target.length + 1];
      row[0] = i;
      for (int j = 1; j <= target.length; j++) {
        int changed = source[i - 1] == target[j - 1] ? 0 : 1;
        int best = Math.min(Math.min(last[j] + 1, row[j - 1] + 1), last[j - 1] + changed);
        if (i > 1 && j > 1 && source[i - 1] == target[j - 2] && source[i - 2] == target[j - 1]) {
          best = Math.min(best, before[j - 2] + 1);
        }
        row[j] = best;
      }
      before = last;
      last = row;
    }
    return last[target.length];
  }
}
