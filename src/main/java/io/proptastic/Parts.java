package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/// Which parts of a shrunk counterexample's values mattered (decision 192): decision 60's check
/// taken inside a value. Each field of a record and each element of a list is drawn as its simplest
/// value, then afresh `PROPTASTIC_REDRAWS` times, everything else held as shrinking left it; a part
/// for which every counted try still fails the same way, and which only ever changed that part of
/// the value as the failure shows it, didn't matter, and the counterexample leaves it out: `[_, _,
/// 0]`, `new Trade(_, _, 2441, 879756)`. Parts that each didn't matter alone are drawn afresh
/// together once more, and are left out only if the failure holds for any of them at once.
///
/// What's left out has to be the part's alone (decision 217). `lists(versions)`, each version made
/// from a major and a minor number, shows one item for both: where only the minor didn't matter,
/// `[_]` would say any version fails. So everything beside the part is drawn afresh as well, and an
/// item that changes then is kept.
final class Parts {
  private Parts() {}

  /// The most parts checked in one failure, the outermost first: so a long list's elements, or its
  /// elements' fields, cost at most this many parts' redraws.
  static final int MOST = 16;

  /// Mixed into the run's seed for the streams a part is drawn afresh from.
  private static final long PARTS = 0x7061_7274_735F_6F66L;

  /// Mixed into the run's seed for the streams what's beside a part is drawn afresh from.
  private static final long BESIDE = 0x6265_7369_6465_7331L;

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
  /// mattered, nor for the draws at `free`, which didn't matter whole (decision 60): each part
  /// tried at its simplest value, then drawn afresh from a stream keyed on `seed`, the rest held as
  /// `draws` were shrunk.
  static List<List<int[]>> parts(
      Trial trial, Relations.Draws draws, List<Integer> free, long seed) {
    var held = new Held(trial, draws.shrunk(), draws.values());
    var ways = new ArrayList<List<int[]>>();
    for (int each = 0; each < draws.values().length; each++) {
      ways.add(new ArrayList<>());
    }
    var alone = alone(held, free, seed);
    var found = alone.size() > 1 && !together(held, alone, seed) ? List.<Found>of() : alone;
    found.forEach(part -> ways.get(part.draw()).add(part.way()));
    return ways;
  }

  /// The parts that each didn't matter alone, outside the draws at `free`, outermost first: a part
  /// inside one already found isn't tried.
  private static List<Found> alone(Held held, List<Integer> free, long seed) {
    var replay = Choices.spanned(held.shrunk());
    if (held.trial().draw(replay) == null) {
      return List.of();
    }
    var found = new ArrayList<Found>();
    var spans = replay.drawn().spans();
    var draws = Relations.draws(spans);
    var whole = free.stream().map(draws::get).toList();
    for (int span : candidates(spans)) {
      if (whole.stream().noneMatch(draw -> draw.holds(spans, span))
          && found.stream().noneMatch(part -> part.holds(spans, span))) {
        var random = new SplittableRandom(Runner.mixed(seed ^ PARTS) + span);
        var part = didntMatter(held, hole(spans, span), random);
        if (part != null && ownsItsItem(held, spans, span, part, seed)) {
          found.add(part);
        }
      }
    }
    return found;
  }

  /// Whether the item `part` changed is its alone: with every span beside the part drawn afresh, as
  /// often as the trial says, the item reads as it did each time, at least half of them drawn. The
  /// check isn't run: only what the draws make is asked.
  private static boolean ownsItsItem(Held held, Spans spans, int span, Found part, long seed) {
    var trial = held.trial();
    var random = new SplittableRandom(Runner.mixed(seed ^ BESIDE) + span);
    var beside = beside(spans, span);
    var read =
        IntStream.range(0, trial.redraws())
            .mapToObj(
                attempt -> beside.stream().map(each -> each.seeded(random.nextLong())).toList())
            .map(holes -> trial.draw(Choices.holed(held.shrunk(), holes)))
            .filter(Objects::nonNull)
            .map(values -> trial.show().item(values[part.draw()], part.way()))
            .toList();
    var item = trial.show().item(held.values()[part.draw()], part.way());
    return read.size() >= trial.fewest() && read.stream().allMatch(item::equals);
  }

  /// What's beside `span` in its draw, in the order drawn: at each span it's inside, the other
  /// spans that one holds.
  private static List<Choices.Hole> beside(Spans spans, int span) {
    var around =
        IntStream.iterate(spans.parent(span), spans::parent)
            .limit(spans.depth(span))
            .boxed()
            .toList();
    return IntStream.range(0, spans.size())
        .filter(other -> around.contains(spans.parent(other)))
        .filter(other -> other != span && !around.contains(other))
        .mapToObj(other -> hole(spans, other))
        .toList();
  }

  /// The part at the span `span`, as a hole drawn as its simplest value.
  private static Choices.Hole hole(Spans spans, int span) {
    return new Choices.Hole(
        spans.from(span), spans.to(span), spans.label(span), spans.depth(span), null);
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
    for (int span = 0; span != spans.size(); span++) {
      if (spans.depth(span) > 0
          && spans.length(span) > 0
          && part(spans.label(span), spans.label(spans.parent(span)))) {
        parts.add(span);
      }
    }
    parts.sort(Comparator.comparingInt(spans::depth));
    return parts.subList(0, Math.min(MOST, parts.size()));
  }

  /// Whether a span labelled `label` inside one labelled `parent` is a part: a field, which only a
  /// record has, or what a list has, its elements.
  private static boolean part(Spans.Label label, Spans.Label parent) {
    return label == Spans.Label.FIELD || parent == Spans.Label.LIST;
  }

  /// The part at `hole`, if it didn't matter: drawn as its simplest value, then afresh as often as
  /// the trial says, every counted try failed as the shrunk input did, at least half counted, and
  /// each that changed the values changed only the one item, the same in each.
  private static @Nullable Found didntMatter(
      Held held, Choices.Hole hole, SplittableRandom random) {
    var trial = held.trial();
    var seen = new Seen(held);
    for (int attempt = 0; attempt <= trial.redraws(); attempt++) {
      // the simplest value first, which shrinking passed by where it could, then fresh ones
      var seed = attempt == 0 ? null : random.nextLong();
      if (!seen.saw(redrawn(held, List.of(hole.seeded(seed))))) {
        return null;
      }
    }
    var place = seen.place;
    return place == null || seen.counted < trial.fewest()
        ? null
        : new Found(hole, place.draw(), place.way());
  }

  /// What the tries of one part have seen so far: how many were counted, and the item they changed.
  private static final class Seen {
    private final Held held;
    private int counted;
    private @Nullable Place place;

    Seen(Held held) {
      this.held = held;
    }

    /// Takes in one try: whether the part may still not matter, as it failed the same way, changing
    /// nothing, or the one item every other try changed.
    boolean saw(Redrawn redrawn) {
      if (redrawn.tried() == Trial.Tried.PASSED) {
        return false;
      }
      var values = redrawn.values();
      if (values == null) {
        return true;
      }
      counted++;
      var changed = changed(held.trial(), held.values(), values);
      if (changed == null) {
        return true;
      }
      if (changed.more() || (place != null && !place.equals(changed))) {
        return false;
      }
      place = changed;
      return true;
    }
  }

  /// One item of one draw's value: the draw's place, and the way into its value.
  // Compared by the way's items, not the array's identity.
  @SuppressWarnings("ArrayRecordComponent")
  record Place(int draw, int[] way) {
    /// Whether this says the values changed in more than one item, or in a whole draw.
    boolean more() {
      return draw < 0;
    }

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
      if (redrawn.tried() == Trial.Tried.PASSED) {
        return false;
      }
      counted += redrawn.values() == null ? 0 : 1;
    }
    return counted >= held.trial().fewest();
  }

  /// How one try went, and the values it drew where it failed as the shrunk input did.
  // Never compared or hashed.
  @SuppressWarnings("ArrayRecordComponent")
  private record Redrawn(Trial.Tried tried, Object @Nullable [] values) {}

  /// One try with each of `holes` drawn afresh: the values it drew if it failed as the shrunk input
  /// did; none if a filter or an assumption rejected it, or it passed.
  private static Redrawn redrawn(Held held, List<Choices.Hole> holes) {
    var trial = held.trial();
    var went = trial.run(Choices.holed(held.shrunk(), holes));
    if (went.tried() != Trial.Tried.FAILED) {
      return new Redrawn(went.tried(), null);
    }
    return new Redrawn(went.tried(), trial.draw(Choices.replay(went.drawn())));
  }
}
