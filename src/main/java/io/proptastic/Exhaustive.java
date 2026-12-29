package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Plain;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/// Every value a small domain draws, for `.exhaustively()` (decision 47): each runs once, in place
/// of random tries, so a pass has checked them all. The values are found by counting through the
/// choices that draw them, each choice's bound found as it's drawn: all 0 first, the simplest, then
/// the last choice raised by 1, and the ones after it back to 0, as an odometer turns, until every
/// choice is at its bound. Each sequence draws one value; draws with more than {@value #MOST} (a
/// list, a string, an unbounded number) are refused.
final class Exhaustive {
  private Exhaustive() {}

  /// The most values `.exhaustively()` runs.
  static final int MOST = 100_000;

  /// The most choices one of a small domain's draws takes. A domain whose values go on growing, a
  /// set that a repeated element leaves the same size, an unbounded list, has sequences each two
  /// choices longer than the last, so counting n of them reads about n² choices: a random pass's
  /// hint over 40,000 tries ran out of memory before it said anything. Past this, the domain isn't
  /// small, whatever its count.
  static final int LONGEST = 1_000;

  /// Each choice sequence `draw` reads, simplest first, if there are at most `most` and none takes
  /// more than [#LONGEST] choices; else none. A draw that a filter or an assumption rejects is
  /// still a sequence, so a domain that filters most of what it draws isn't small.
  static Optional<List<TypedChoices>> every(Consumer<Choices> draw, int most) {
    var found = new ArrayList<TypedChoices>();
    long[] prefix = {};
    while (found.size() < most) {
      var choices = Choices.replay(TypedChoices.untyped(prefix));
      try {
        draw.accept(choices);
      } catch (Source.Rejected | Choices.Overrun rejected) {
        // still a sequence the domain draws: counted toward the most
      }
      // up to 100,000 sequences are kept, and none is searched: no encodings, for the memory
      var drawn = choices.drawn().unencoded();
      if (drawn.values().length > LONGEST) {
        return Optional.empty();
      }
      // Up to 100,000 kept: without their spans, which a replay works out again (decision 108)
      found.add(drawn.withSpans(Spans.none()));
      if (atLeast(found.size(), drawn, most) > most) {
        return Optional.empty();
      }
      var next = next(drawn);
      if (next.isEmpty()) {
        return Optional.of(List.copyOf(found));
      }
      prefix = next.get();
    }
    return Optional.empty();
  }

  /// The fewest sequences there can be, `found` of them so far, `drawn` the last, or some number
  /// past `most`: each choice still takes the values up to its bound in turn, each at least one
  /// sequence of its own, so a domain with too many is told by its first few draws, not after
  /// counting to `most`.
  private static long atLeast(int found, TypedChoices drawn, int most) {
    var values = drawn.values();
    var bounds = drawn.bounds();
    long least = found;
    for (int at = 0; at < values.length; at++) {
      var left = bounds[at] - values[at];
      // past 2^63 as unsigned, it's negative
      least += left < 0 ? most : Math.min(left, most);
    }
    return least;
  }

  /// `sideAndSizeAgree passed all 24 ways it draws · 2 discarded`: what a pass of every value
  /// checked, the discarded ones those a filter or an assumption rejected. It counts ways, as the
  /// hint does, since two can draw one value (decision 198).
  static String passed(String property, int ran, int discarded) {
    return Plain.format(
        "%s passed %s%s",
        property,
        ran == 1 ? "the 1 way it draws" : Plain.format("all %,d ways it draws", ran),
        discarded == 0 ? "" : Plain.format(" · %,d discarded", discarded));
  }

  /// `feeTest passed 100 tries · this draws 40 ways: .exhaustively() checks them all`: the hint a
  /// random pass gives when its draws have no more ways to go than it tried. A way is a sequence of
  /// choices, one try of `.exhaustively()`, and two can draw one value, so it never says values
  /// (decision 196).
  static String hint(String property, int tried, int ways) {
    return Plain.format(
        "%s passed %,d %s · this draws %,d %s: .exhaustively() checks them all",
        property, tried, tried == 1 ? "try" : "tries", ways, ways == 1 ? "way" : "ways");
  }

  /// The sequence after `drawn`: its last choice below its bound raised by 1.
  static Optional<long[]> next(TypedChoices drawn) {
    var values = drawn.values();
    var bounds = drawn.bounds();
    for (int at = values.length - 1; at >= 0; at--) {
      if (Long.compareUnsigned(values[at], bounds[at]) < 0) {
        var next = Arrays.copyOf(values, at + 1);
        next[at]++;
        return Optional.of(next);
      }
    }
    return Optional.empty();
  }
}
