package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import org.jspecify.annotations.Nullable;

/// Which parts of a shrunk counterexample's values mattered (decision 192): decision 60's check
/// taken inside a value. Each field of a record and each element of a list is drawn as its simplest
/// value, then afresh `PROPTASTIC_REDRAWS` times, everything else held as shrinking left it; a part
/// for which every counted try still fails the same way, and which only ever changed that part of
/// the value as the failure shows it, didn't matter, and the counterexample leaves it out: `[_, _,
/// 0]`, `new Trade(_, _, 2441, 879756)`. Parts that each didn't matter alone are drawn afresh
/// together once more, and are left out only if the failure holds for any of them at once.
final class Parts {
  private Parts() {}

  /// The most parts checked in one failure, the outermost first: so a long list's elements, or its
  /// elements' fields, cost at most this many parts' redraws.
  static final int MOST = 16;

  /// Mixed into the run's seed for the streams a part is drawn afresh from.
  private static final long PARTS = 0x7061_7274_735F_6F66L;

  /// Mixed into the run's seed for the stream the parts are drawn afresh from together.
  private static final long TOGETHER = 0x746F_6765_7468_6572L;

  /// A part that didn't matter: where it is in the choices, and its draw and the way to it in the
  /// draw's value, as [io.proptastic.core.Show#differs] gives it.
  // Never compared or hashed.
  @SuppressWarnings("ArrayRecordComponent")
  private record Found(Choices.Hole hole, int draw, int[] way) {
    /// Whether the span `span` is inside this part, so is left out with it.
    boolean holds(Spans spans, int span) {
      return hole.from() <= spans.from(span) && spans.to(span) <= hole.to();
    }
  }

  /// Each draw's parts that didn't matter, as ways into its value, none for a draw whose parts all
  /// mattered: each part tried at its simplest value, then drawn afresh from a stream keyed on
  /// `seed`, the rest held at `shrunk`'s, which draw `values`.
  static List<List<int[]>> parts(Trial trial, TypedChoices shrunk, Object[] values, long seed) {
    var replay = Choices.spanned(shrunk);
    var ways = new ArrayList<List<int[]>>();
    for (int each = 0; each < values.length; each++) {
      ways.add(new ArrayList<>());
    }
    if (trial.draw(replay) == null) {
      return ways;
    }
    var spans = replay.drawn().spans();
    var found = new ArrayList<Found>();
    for (int span : candidates(spans)) {
      if (found.stream().noneMatch(part -> part.holds(spans, span))) {
        var hole =
            new Choices.Hole(
                spans.from(span), spans.to(span), spans.label(span), spans.depth(span), null);
        var random = new SplittableRandom(Runner.mixed(seed ^ PARTS) + span);
        var part = free(new Held(trial, shrunk, values), hole, random);
        if (part != null) {
          found.add(part);
        }
      }
    }
    if (found.size() > 1 && !together(new Held(trial, shrunk, values), found, seed)) {
      found.clear();
    }
    found.forEach(part -> ways.get(part.draw()).add(part.way()));
    return ways;
  }

  /// The property, the shrunk input's choices and the values they draw.
  // Never compared or hashed.
  @SuppressWarnings("ArrayRecordComponent")
  private record Held(Trial trial, TypedChoices shrunk, Object[] values) {}

  /// The spans that are parts of a value, outermost first: each field of a record, and each element
  /// of a list. A property's own draws aren't, as decision 60 checks them, nor a set's elements, a
  /// map's entries or a string's characters, whose order or text isn't theirs alone to change.
  static List<Integer> candidates(Spans spans) {
    var parts = new ArrayList<Integer>();
    for (int span = 0; span < spans.size(); span++) {
      int parent = spans.parent(span);
      if (parent >= 0 && spans.length(span) > 0 && part(spans.label(span), spans.label(parent))) {
        parts.add(span);
      }
    }
    parts.sort(Comparator.comparingInt(spans::depth));
    return parts.subList(0, Math.min(MOST, parts.size()));
  }

  /// Whether a span labelled `label` inside one labelled `parent` is a part.
  private static boolean part(Spans.Label label, Spans.Label parent) {
    return (label == Spans.Label.FIELD && parent == Spans.Label.RECORD)
        || (label == Spans.Label.ELEMENT && parent == Spans.Label.LIST);
  }

  /// The part at `hole`, if it didn't matter: drawn as its simplest value, then afresh as often as
  /// the trial says, every counted try failed as the shrunk input did, at least half counted, and
  /// each that changed the values changed only the one item, the same in each.
  private static @Nullable Found free(Held held, Choices.Hole hole, SplittableRandom random) {
    var trial = held.trial();
    int counted = 0;
    @Nullable Place place = null;
    for (int attempt = 0; attempt <= trial.redraws(); attempt++) {
      // the simplest value first, which shrinking passed by where it could, then fresh ones
      var seed = attempt == 0 ? null : random.nextLong();
      var redrawn = redrawn(held, List.of(hole.seeded(seed)));
      if (redrawn == REJECTED) {
        continue;
      }
      if (redrawn == null) {
        return null;
      }
      counted++;
      var changed = changed(trial, held.values(), redrawn);
      if (changed == MORE || (changed != null && place != null && !place.equals(changed))) {
        return null;
      }
      place = changed == null ? place : changed;
    }
    return place == null || counted < trial.fewest()
        ? null
        : new Found(hole, place.draw(), place.way());
  }

  /// One item of one draw's value: the draw's place, and the way into its value.
  // Compared by the way's items, not the array's identity.
  @SuppressWarnings("ArrayRecordComponent")
  private record Place(int draw, int[] way) {
    @Override
    public boolean equals(@Nullable Object other) {
      return other instanceof Place place && place.draw == draw && Arrays.equals(place.way, way);
    }

    @Override
    public int hashCode() {
      return 31 * draw + Arrays.hashCode(way);
    }
  }

  /// What [#changed] says of values changed in more than one item, or in a whole draw.
  private static final Place MORE = new Place(-1, new int[0]);

  /// What [#redrawn] says of a try a filter or an assumption rejected.
  private static final Object[] REJECTED = new Object[0];

  /// Where `redrawn` changed `values`, as the failure shows them: null where it didn't; the draw
  /// and the item in it that can be left out when it changed one; else [#MORE].
  static @Nullable Place changed(Trial trial, Object[] values, Object[] redrawn) {
    @Nullable Place found = null;
    for (int draw = 0; draw < values.length; draw++) {
      var way = trial.show().differs(values[draw], redrawn[draw]);
      if (way != null) {
        if (found != null || !trial.show().elidable(values[draw], way)) {
          return MORE;
        }
        found = new Place(draw, way);
      }
    }
    return found;
  }

  /// Whether the parts `found`, drawn afresh all at once as often as the trial says, still fail as
  /// the shrunk input did every counted time, at least half of them counted.
  private static boolean together(Held held, List<Found> found, long seed) {
    var random = new SplittableRandom(Runner.mixed(seed ^ TOGETHER));
    int counted = 0;
    for (int attempt = 0; attempt < held.trial().redraws(); attempt++) {
      var holes = found.stream().map(part -> part.hole().seeded(random.nextLong())).toList();
      var redrawn = redrawn(held, holes);
      if (redrawn == null) {
        return false;
      }
      counted += redrawn == REJECTED ? 0 : 1;
    }
    return counted >= held.trial().fewest();
  }

  /// The values one try with each of `holes` drawn afresh drew, if it failed as the shrunk input
  /// did; [#REJECTED] if a filter or an assumption rejected it; null if it passed.
  private static Object @Nullable [] redrawn(Held held, List<Choices.Hole> holes) {
    var trial = held.trial();
    var ran = trial.run(Choices.holed(held.shrunk(), holes));
    return switch (ran.tried()) {
      case REJECTED -> REJECTED;
      case PASSED -> null;
      case FAILED -> {
        var values = trial.draw(Choices.replay(ran.drawn()));
        yield values == null ? REJECTED : values;
      }
    };
  }
}
