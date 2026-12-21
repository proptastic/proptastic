package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SplittableRandom;
import org.jspecify.annotations.Nullable;

/// How a shrunk counterexample's draws relate (decision 193): a later draw of the same type as an
/// earlier one, equal to it, one more, one less or its negation, said by it on the counterexample
/// line, `a = 0, b = a + 1`, where the failure holds whatever the earlier draw is so long as the
/// later one follows it. The earlier draw is tried at its simplest value, then drawn afresh
/// `PROPTASTIC_REDRAWS` times, the later one made to follow it and the rest held as shrinking left
/// them; the relation is said when every counted try fails the same way, and at least half are
/// counted.
final class Relations {
  private Relations() {}

  /// The most relations checked in one failure, so a property of many draws of one type costs at
  /// most this many relations' redraws.
  static final int MOST = 4;

  /// Mixed into the run's seed for the streams an earlier draw is drawn afresh from.
  private static final long RELATIONS = 0x7265_6C61_7465_7300L;

  /// How far a later draw's last choice is moved from the earlier draw's to make it follow: a
  /// number one more, one less or negated is a choice or a few from it.
  private static final int[] NUDGES = {0, 1, -1, 2, -2, 3, -3, 4, -4};

  /// How a later draw follows an earlier one.
  enum Relation {
    /// `b = a`
    SAME,
    /// `b = a + 1`
    NEXT,
    /// `b = a - 1`
    PREVIOUS,
    /// `b = -a`
    NEGATED;

    /// The relation the draw written `later` holds to the one written `earlier`, as an event writes
    /// each, whole numbers in decimal when `whole`; null if it holds none of them.
    static @Nullable Relation between(String earlier, String later, boolean whole) {
      if (earlier.equals(later)) {
        return SAME;
      }
      if (!whole) {
        return null;
      }
      for (var relation : List.of(NEXT, PREVIOUS, NEGATED)) {
        if (later.equals(relation.applied(earlier))) {
          return relation;
        }
      }
      return null;
    }

    /// What a draw that follows one written `earlier` this way is written as; null where it isn't a
    /// whole number, or the relation says nothing new, as `-0` is `0`.
    @Nullable String applied(String earlier) {
      if (this == SAME) {
        return earlier;
      }
      BigInteger number;
      try {
        number = new BigInteger(earlier);
      } catch (NumberFormatException e) {
        return null;
      }
      return switch (this) {
        case NEXT -> number.add(BigInteger.ONE).toString();
        case PREVIOUS -> number.subtract(BigInteger.ONE).toString();
        default -> number.signum() == 0 ? null : number.negate().toString();
      };
    }

    /// The relation as the counterexample says it, by the earlier draw's `name`: `a + 1`.
    String said(String name) {
      return switch (this) {
        case SAME -> name;
        case NEXT -> name + " + 1";
        case PREVIOUS -> name + " - 1";
        case NEGATED -> "-" + name;
      };
    }
  }

  /// Each draw said by an earlier one, where a relation holds, as the counterexample says it, `a +
  /// 1`; null for the others. Only a draw with a name can be said, and only by one with a name, of
  /// its type; none that is `kept` as it is, as a draw that didn't matter or whose parts are left
  /// out is.
  static List<@Nullable String> related(Trial trial, Draws draws, boolean[] kept, long seed) {
    int count = draws.values().length;
    var said = new ArrayList<@Nullable String>(Arrays.asList(new String[count]));
    var fields = fields(trial, draws.shrunk());
    if (fields.size() != count) {
      return said;
    }
    var check = new Check(trial, draws, fields, seed);
    for (int later = 1; later < count && check.checked < MOST; later++) {
      if (!kept[later]) {
        said.set(later, check.said(later, kept));
      }
    }
    return said;
  }

  /// The check of each later draw against the earlier ones, and how many relations it has checked.
  private static final class Check {
    private final Trial trial;
    private final Draws draws;
    private final List<Field> fields;
    private final long seed;
    private int checked;

    Check(Trial trial, Draws draws, List<Field> fields, long seed) {
      this.trial = trial;
      this.draws = draws;
      this.fields = fields;
      this.seed = seed;
    }

    /// The draw at `later` as the first earlier one it follows says it, none `kept`; null if none
    /// does, or the relations checked reach [#MOST].
    @Nullable String said(int later, boolean[] kept) {
      int count = draws.values().length;
      for (int earlier = 0; earlier < later && checked < MOST; earlier++) {
        var relation = kept[earlier] ? null : draws.relation(trial, earlier, later);
        if (relation != null) {
          checked++;
          var random =
              new SplittableRandom(Runner.mixed(seed ^ RELATIONS) + (long) earlier * count + later);
          var pair = new Pair(earlier, later, relation, fields.get(earlier));
          if (holds(trial, draws.shrunk(), pair, random)) {
            return relation.said(draws.name(earlier));
          }
        }
      }
      return null;
    }
  }

  /// What the check of relations knows of the draws: the shrunk input's choices, the values they
  /// draw, and each draw's name, null for none.
  // Never compared or hashed.
  @SuppressWarnings("ArrayRecordComponent")
  record Draws(TypedChoices shrunk, Object[] values, List<@Nullable String> names) {
    /// The relation the draw at `later` holds to the one at `earlier`, if both have names and share
    /// a type.
    @Nullable Relation relation(Trial trial, int earlier, int later) {
      if (names.get(earlier) == null || names.get(later) == null) {
        return null;
      }
      var kind = kind(values[earlier]);
      if (kind == null || !kind.equals(kind(values[later]))) {
        return null;
      }
      var raw = trial.show().raw();
      return Relation.between(
          raw.value(values[earlier]), raw.value(values[later]), whole(values[earlier]));
    }

    /// The name of the draw at `place`, which has one.
    String name(int place) {
      return Objects.requireNonNull(names.get(place));
    }
  }

  /// A value's type as the relations compare them: a collection by its kind, as `List.of` and `new
  /// ArrayList<>()` are both lists; null for a null.
  static @Nullable String kind(@Nullable Object value) {
    if (value == null) {
      return null;
    }
    for (var kind : List.of(List.class, Set.class, Map.class, Collection.class)) {
      if (kind.isInstance(value)) {
        return kind.getName();
      }
    }
    return value.getClass().getName();
  }

  /// Whether `value` is a whole number, compared with another as a number.
  static boolean whole(@Nullable Object value) {
    return value instanceof Integer
        || value instanceof Long
        || value instanceof Short
        || value instanceof Byte
        || value instanceof BigInteger;
  }

  /// Where a draw's choices are: from its first to the place past its last.
  record Field(int from, int to) {
    /// Whether the span `span` is inside this draw.
    boolean holds(Spans spans, int span) {
      return from <= spans.from(span) && spans.to(span) <= to;
    }
  }

  /// The property's draws' spans, each `[from, to)`, as `choices` draw them; none if they can't be
  /// drawn.
  static List<Field> fields(Trial trial, TypedChoices choices) {
    var replay = Choices.spanned(choices);
    if (trial.draw(replay) == null) {
      return List.of();
    }
    return draws(replay.drawn().spans());
  }

  /// The spans of the property's draws, at the top, in order.
  static List<Field> draws(Spans spans) {
    var fields = new ArrayList<Field>();
    for (int span = 0; span < spans.size(); span++) {
      if (spans.parent(span) == -1 && spans.label(span) == Spans.Label.DRAW) {
        fields.add(new Field(spans.from(span), spans.to(span)));
      }
    }
    return fields;
  }

  /// A relation to check: the later draw following the earlier one, whose field is drawn afresh.
  record Pair(int earlier, int later, Relation relation, Field field) {}

  /// Whether the property fails as the shrunk input did every counted time the earlier draw of
  /// `pair` is drawn as its simplest value, then afresh as often as the trial says, and the later
  /// one follows it, at least half counted. A try whose later draw can't be made to follow, or that
  /// a filter or an assumption rejects, isn't counted.
  private static boolean holds(
      Trial trial, TypedChoices shrunk, Pair pair, SplittableRandom random) {
    int counted = 0;
    for (int attempt = 0; attempt <= trial.redraws(); attempt++) {
      // the earlier draw's simplest value first, then fresh ones
      var seed = attempt == 0 ? null : random.nextLong();
      var candidate = following(trial, shrunk, pair, seed);
      if (candidate != null) {
        var tried = trial.run(Choices.replay(candidate)).tried();
        if (tried == Trial.Tried.PASSED) {
          return false;
        }
        counted += tried == Trial.Tried.FAILED ? 1 : 0;
      }
    }
    return counted >= trial.fewest();
  }

  /// The choices of `shrunk` with `pair`'s earlier draw drawn afresh from `seed`, or as its
  /// simplest value where that's null, and its later one made to follow it: a copy of the earlier
  /// draw's new choices, its last moved by a few, the first that draws the value the relation asks;
  /// null if none does.
  static @Nullable TypedChoices following(
      Trial trial, TypedChoices shrunk, Pair pair, @Nullable Long seed) {
    var hole = new Choices.Hole(pair.field().from(), pair.field().to(), Spans.Label.DRAW, 0, seed);
    var holed = Choices.holed(shrunk, List.of(hole));
    var values = trial.draw(holed);
    var drawn = holed.drawn();
    var fields = draws(drawn.spans());
    if (values == null || fields.size() != values.length) {
      return null;
    }
    var earlier = trial.show().raw().value(values[pair.earlier()]);
    var wanted = pair.relation().applied(earlier);
    return wanted == null ? null : nudging(trial, drawn, fields, new Wanted(pair, earlier, wanted));
  }

  /// A relation to make: `pair`'s earlier draw written `earlier`, and its later written `later`.
  private record Wanted(Pair pair, String earlier, String later) {}

  /// `drawn`, its draws at `fields`, with the wanted pair's later draw a copy of its earlier one's
  /// choices, the last nudged until the two draw the values `wanted` writes; null if no nudge does.
  private static @Nullable TypedChoices nudging(
      Trial trial, TypedChoices drawn, List<Field> fields, Wanted wanted) {
    var pair = wanted.pair();
    var raw = trial.show().raw();
    var fresh = drawn.slice(fields.get(pair.earlier()).from(), fields.get(pair.earlier()).to());
    var later = fields.get(pair.later());
    for (int nudge : NUDGES) {
      var copy = nudged(fresh, nudge);
      if (copy != null) {
        var candidate =
            TypedChoices.joined(
                drawn.slice(0, later.from()), copy, drawn.slice(later.to(), drawn.size()));
        var made = trial.draw(Choices.replay(candidate));
        if (made != null
            && wanted.later().equals(raw.value(made[pair.later()]))
            && wanted.earlier().equals(raw.value(made[pair.earlier()]))) {
          return candidate;
        }
      }
    }
    return null;
  }

  /// `choices` with the last moved by `nudge`, if it stays within its bound; null if not, or there
  /// are none.
  static @Nullable TypedChoices nudged(TypedChoices choices, int nudge) {
    int last = choices.size() - 1;
    if (last < 0) {
      return null;
    }
    long value = choices.value(last);
    long moved = value + nudge;
    int order = Long.compareUnsigned(moved, value);
    boolean wrapped = nudge < 0 ? order > 0 : order < 0;
    boolean within = Long.compareUnsigned(moved, choices.bound(last)) <= 0;
    return wrapped || !within ? null : choices.with(last, moved);
  }
}
