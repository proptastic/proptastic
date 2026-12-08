package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.Spans;
import io.proptastic.core.TypedChoices;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The {@code source} in a named domain, {@code domain(source -> new Trade(source.draw(symbols()),
 * …))}: draws values from other domains, in order, from one try's choices.
 */
public final class Source {
  /** How many values a filter draws before it gives up on the try. */
  static final int FILTER_ATTEMPTS = 100;

  private final Choices choices;

  /** Whether a value drawn so far is in a region zone, whose rules come from the tz database. */
  private boolean regionZones;

  /** Whether this draws only to check another way of drawing a value, which says nothing more. */
  private final boolean checking;

  /** Which of the property's draws is drawing now, by its place, for the sizes it draws. */
  private int draw;

  /** How many sized values the one drawing now is inside: 0 for a draw's own value. */
  private int inside;

  /**
   * How to write each value a domain with {@code .writtenAs(…)} drew, by the value itself, not its
   * {@code equals}: so a value keeps its source form wherever it ends up, in a list or a record,
   * and an equal value drawn elsewhere isn't taken for it (decision 95).
   */
  private final IdentityHashMap<Object, Supplier<String>> written = new IdentityHashMap<>();

  /**
   * What each of a law's draws took, by the draw, so the next can draw its value again, or near it
   * (decisions 150, 151 and 171).
   */
  private final IdentityHashMap<Object, Drawn> remembered = new IdentityHashMap<>();

  /** The hints a replay's leaves take, in order, each the first that has a neighbour for it. */
  private long[] hints = Drawn.NO_HINTS;

  /** How many of {@link #hints} a leaf has taken. */
  private int taken;

  Source(Choices choices) {
    this(choices, false);
  }

  private Source(Choices choices, boolean checking) {
    this.choices = choices;
    this.checking = checking;
  }

  /** Keeps what {@code draw} took, so a later draw can draw its value again, or near it. */
  void remember(Object draw, Drawn drawn) {
    remembered.put(draw, drawn);
  }

  /** Keeps the choices each draw {@code other} drew took, for a draw drawn after them here. */
  void rememberAll(Source other) {
    remembered.putAll(other.remembered);
  }

  /** What {@code draw} took, if it drew in this try. */
  @Nullable Drawn remembered(Object draw) {
    return remembered.get(draw);
  }

  /**
   * A separate value {@code domain} draws from {@code drawn}'s choices, its leaves taking its
   * hints, without drawing from this try's.
   */
  <T> T again(Domain<T> domain, Drawn drawn) {
    return domain.drawFrom(replaying(drawn));
  }

  /** A source that replays {@code drawn}'s choices and hands its leaves its hints. */
  static Source replaying(Drawn drawn) {
    var replay = new Source(Choices.replay(drawn.choices()), true);
    replay.hints = drawn.hints();
    return replay;
  }

  /** Whether a leaf has taken every hint this source was given. */
  boolean tookEveryHint() {
    return taken == hints.length;
  }

  /**
   * {@code value}, which the leaf {@code domain} drew, moved to its neighbour for each hint left
   * that it has one for, in order (decision 171): a leaf with neighbours draws through this.
   */
  <T> T near(Domain<T> domain, T value) {
    T near = value;
    while (taken < hints.length) {
      var moved = domain.neighbour(near, hints[taken]);
      if (moved == null) {
        break;
      }
      near = moved;
      taken++;
    }
    return near;
  }

  /**
   * The choices one of a law's draws took and the hints its leaves took, in order: replayed, they
   * draw the same value again (decision 171).
   */
  @SuppressWarnings("ArrayRecordComponent") // never compared or hashed, only replayed
  record Drawn(TypedChoices choices, long[] hints) {
    static final long[] NO_HINTS = {};

    /** These, with {@code hint} after the hints. */
    Drawn hinted(long hint) {
      var more = java.util.Arrays.copyOf(hints, hints.length + 1);
      more[hints.length] = hint;
      return new Drawn(choices, more);
    }

    /** These, with the choice at {@code index} moved to {@code value}. */
    Drawn moved(int index, long value) {
      return new Drawn(choices.with(index, value), hints);
    }
  }

  /** Marks that a value was drawn in a region zone, so a failure names the tzdb version. */
  void drewRegionZone() {
    regionZones = true;
  }

  /** Whether any value drawn from this source was in a region zone (decision 91). */
  boolean drewRegionZones() {
    return regionZones;
  }

  /** Says that {@code value} is written as source as {@code form} says, when a pin line asks. */
  void written(Object value, Supplier<String> form) {
    if (!checking) {
      written.put(value, form);
    }
  }

  /** The source forms of the values drawn so far, by the value itself, for {@code Show}. */
  IdentityHashMap<Object, Supplier<String>> written() {
    return written;
  }

  /** Says the property's draw at {@code place} draws next, so its sizes are counted under it. */
  void drawing(int place) {
    draw = place;
    inside = 0;
  }

  /** Starts a sized value: the depth it's at, for {@link #sized} once its size is known. */
  int sizing() {
    return inside++;
  }

  /**
   * Says a sized value of {@code kind} that {@link #sizing} started at {@code depth} has {@code
   * size} elements, for the run's statistics, when a try that is counted draws it (decision 100).
   */
  void sized(int depth, Sizes.Kind kind, int size) {
    inside = depth;
    var sizes = Runner.SIZES.get();
    if (sizes != null && !checking) {
      sizes.add(new Sizes.Drawn(draw, depth == 0, kind, size));
    }
  }

  /** A value from {@code domain}. */
  public <T> T draw(Domain<T> domain) {
    return domain.drawFrom(this);
  }

  /**
   * A choice in {@code [0, max]}, {@code max} unsigned, recorded with its bound. Every domain draws
   * through this and {@link #flag}, never from the sequence itself, so each number it reads is
   * typed.
   */
  long choice(long max) {
    return choices.choice(max);
  }

  /**
   * A choice in {@code [0, max]} as {@link #choice(long)} draws it, but at random one of {@code
   * likely} with probability {@code p}: where a domain knows bugs live.
   */
  long choice(long max, long[] likely, double p) {
    return choices.choice(max, likely, p);
  }

  /**
   * As {@link #choice(long, long[], double)}, for a value {@code encoding} turns into the choice:
   * see {@link Choices#choice(long, long[], double, TypedChoices.Encoding)}.
   */
  long choice(long max, long[] likely, double p, TypedChoices.Encoding encoding) {
    return choices.choice(max, likely, p, encoding);
  }

  /** A choice in {@code [0, max]}, evenly at random: see {@link Choices#even}. */
  long even(long max) {
    return choices.even(max);
  }

  /** As {@link #even(long)}, but at random one of {@code likely} with probability {@code p}. */
  long even(long max, long[] likely, double p) {
    return choices.even(max, likely, p);
  }

  /**
   * At random, with probability {@code p}, one of {@code count} picks: see {@link Choices#lean}.
   */
  int lean(double p, int count) {
    return choices.lean(p, count);
  }

  /** At random, the next draws' choices: see {@link Choices#write}. */
  void write(long... values) {
    choices.write(values);
  }

  /** At random, the next wide draw's index: see {@link Choices#writeWide}. */
  void writeWide(java.math.BigInteger index, java.math.BigInteger max) {
    choices.writeWide(index, max);
  }

  /** A choice of 0 or 1, recorded with its bound; at random, 1 with probability {@code p}. */
  boolean flag(double p) {
    return choices.flag(p);
  }

  /** A choice in {@code [0, max]} as wide as it needs: see {@link Choices#wide}. */
  java.math.BigInteger wide(java.math.BigInteger max) {
    return choices.wide(max);
  }

  /** Whether to draw an edge value this time: see {@link Choices#edge}. */
  boolean edge(double p) {
    return choices.edge(p);
  }

  /** Opens a span labelled {@code label} at the next choice: see {@link Choices#open}. */
  int open(Spans.Label label) {
    return choices.open(label);
  }

  /** Opens a span labelled {@code label} at {@code mark}, a choice already drawn. */
  int open(Spans.Label label, int mark) {
    return choices.open(label, mark);
  }

  /** Ends {@code span}, which {@link #open} gave, after the last choice drawn. */
  void close(int span) {
    choices.close(span);
  }

  /** A value from {@code domain}, in a span labelled {@code label}. */
  <T> T draw(Spans.Label label, Domain<T> domain) {
    return draw(label, choices.mark(), domain);
  }

  /**
   * A value from {@code domain}, in a span labelled {@code label} from {@code mark}, a choice
   * already drawn, such as the flag that said an element follows.
   */
  <T> T draw(Spans.Label label, int mark, Domain<T> domain) {
    int span = choices.open(label, mark);
    T value = domain.drawFrom(this);
    choices.close(span);
    return value;
  }

  /** Where the next choice goes: the place a draw starts, for {@link #plainly}. */
  int mark() {
    return choices.mark();
  }

  /** The choices drawn from {@code mark} on, as {@link #mark} gave it. */
  TypedChoices since(int mark) {
    return choices.drawnSince(mark);
  }

  /**
   * Says that {@code value}, an edge {@code domain} drew from {@code mark} on, is what its plain
   * path draws from {@code plain}: so shrinking orders it by that value, and can go on from there
   * to a smaller one (decision 80). Checked by drawing it, so choices that draw anything else, or
   * none, say nothing.
   */
  <T> void plainly(int mark, Domain<T> domain, T value, long @Nullable [] plain) {
    if (checking) {
      return;
    }
    var drawing = drawing(domain, value, plain);
    if (drawing != null) {
      choices.plainly(mark, drawing.plain());
    }
  }

  /**
   * Says that {@code value}, which {@code domain}'s plain path drew from {@code mark} on, is one of
   * its edges, which {@code edge} draws: so shrinking can go on among the edges (decision 80).
   * Checked by drawing it, as {@link #plainly} is.
   */
  <T> void asEdge(int mark, Domain<T> domain, T value, long @Nullable [] edge) {
    if (checking) {
      return;
    }
    var drawing = drawing(domain, value, edge);
    if (drawing != null) {
      choices.asEdge(mark, drawing);
    }
  }

  /** The choices {@code domain} draws {@code value} from, typed, if {@code from} draws it. */
  private static <T> @Nullable TypedChoices drawing(
      Domain<T> domain, T value, long @Nullable [] from) {
    if (from == null) {
      return null;
    }
    var replay = Choices.replay(TypedChoices.untyped(from));
    T drawn;
    try {
      drawn = domain.drawFrom(new Source(replay, true));
    } catch (RuntimeException e) {
      return null;
    }
    return Objects.deepEquals(drawn, value) ? replay.drawn() : null;
  }

  /** Thrown to discard a try: an assumption or a filter rejected its input. */
  static final class Rejected extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** What rejected it, as the person wrote it: {@code assume()}, {@code a filter}. */
    final String by;

    Rejected(String by, String why) {
      super(why, null, false, false);
      this.by = by;
    }
  }
}
