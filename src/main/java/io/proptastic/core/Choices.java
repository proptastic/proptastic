package io.proptastic.core;

import io.proptastic.Internal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;

/**
 * The choice sequence a try draws from. Every domain asks it for choices, unsigned whole numbers in
 * {@code [0, max]}, and nothing else: so one sequence of longs replays a try exactly, a shrinker
 * can work on the numbers without knowing the domains, and a fuzzer's byte buffer can drive the
 * same property.
 *
 * <p>A choice of 0 is always the simplest value a domain can draw: a list's end, an int's 0.
 *
 * <p>Choices are typed: each is kept with its bound, the {@code max} it was drawn under, so a saved
 * failure says what each number meant. A byte buffer is only one way of making choices; the bytes
 * themselves are never what is kept, as many byte strings map to one choice.
 */
@Internal
public abstract class Choices {
  /** Choices that keep no spans. */
  protected Choices() {
    this(false);
  }

  /** Choices that keep each draw's span if {@code spanning} says. */
  protected Choices(boolean spanning) {
    this.spanning = spanning;
  }

  private long[] drawn = new long[16];
  private long[] bounds = new long[16];
  private TypedChoices.@Nullable Encoding[] encodings = new TypedChoices.Encoding[16];
  private int size;

  /** Whether any choice drawn so far has an encoding, so {@link #drawn} keeps them. */
  private boolean encoded;

  /** The spans an edge was drawn in that its domain's plain path draws too, in order, apart. */
  private final List<Form> plainly = new ArrayList<>();

  /** The spans a plain path drew one of its domain's edges in, in order, apart. */
  private final List<Form> asEdges = new ArrayList<>();

  /** Where each day drawn from its place is, a time on it drawn next; kept only where spans are. */
  private final List<Integer> days = new ArrayList<>();

  /** Each span's label, in the order they opened; none until a span opens. */
  private Spans.Label[] spanLabels = NO_LABELS;

  /**
   * Each span's first choice, the place past its last (-1 while open) and its parent, by threes.
   */
  private int[] spanPlaces = NO_PLACES;

  private int spans;

  /**
   * Whether {@link #spans} handed the arrays out, so the next span closed copies them first: a
   * try's spans are read once it has drawn, so they are seldom copied at all. A span opened writes
   * only past the spans handed out, which never read there.
   */
  private boolean spansShared;

  /**
   * Whether these choices keep each draw's span: only a replay a shrinker asks for does, so a
   * random try draws as fast as it did without them (decision 108).
   */
  private final boolean spanning;

  private static final Spans.Label[] NO_LABELS = {};
  private static final int[] NO_PLACES = {};

  /** The innermost span open now; -1 for none. */
  private int innermost = -1;

  /** The choices from {@code from} to {@code to} drew what {@code other} draws another way. */
  private record Form(int from, int to, TypedChoices other) {}

  /** The input can't be drawn from what's left: a byte buffer ran out. The try is discarded. */
  @Internal
  public static final class Overrun extends RuntimeException {
    private static final long serialVersionUID = 1L;

    Overrun() {
      super("the choice sequence ran out", null, false, false);
    }
  }

  /** A choice in {@code [0, max]}, {@code max} unsigned. */
  public final long choice(long max) {
    return record(writing() ? written() : raw(max, Double.NaN), max);
  }

  /** The choices {@link #write} gave that are still to be drawn, in order; none but at random. */
  private long[] toWrite = NONE;

  private int writtenAt;

  /**
   * At random, makes the next draws {@code values}, in order, each within its bound, so a domain
   * can write a value of several choices at once, a grapheme cluster's characters: they're recorded
   * as any choices are, so a replay reads them as it would had each been drawn so. A replay or a
   * byte buffer draws its own, so this does nothing there.
   */
  public final void write(long... values) {
    if (atRandom()) {
      toWrite = values.clone();
      writtenAt = 0;
    }
  }

  /** Whether these choices are drawn at random, so {@link #lean} and {@link #write} act. */
  protected boolean atRandom() {
    return false;
  }

  /**
   * At random, with probability {@code p}, one of {@code count} picks, each as likely; else -1, and
   * always -1 from a replay or a byte buffer, and while choices {@link #write} gave are still to be
   * drawn, so a lean never cuts one short. Nothing is recorded: it only says where a random draw
   * leans, as {@link #write} then writes it, never what choices mean.
   */
  public final int lean(double p, int count) {
    return count > 0 && !writing() ? leanAtRandom(p, count) : -1;
  }

  /** {@link #lean}'s pick; only a random source leans. */
  protected int leanAtRandom(double p, int count) {
    return -1;
  }

  private boolean writing() {
    return writtenAt < toWrite.length;
  }

  /** The next value {@link #write} gave, which its domain made within the draw's bound. */
  private long written() {
    return toWrite[writtenAt++];
  }

  /**
   * A choice in {@code [0, max]} that, drawn at random, is as likely to be any one as another: for
   * picking among equals, as {@code elements} does, where leaning to the small ones would weigh the
   * first values more. It is recorded as any choice is, so shrinking still lowers it.
   */
  public final long even(long max) {
    return even(max, NONE, 0);
  }

  /**
   * A choice in {@code [0, max]} drawn evenly at random, except that with probability {@code p} it
   * is one of {@code likely}: for any number in a range, and its ends.
   */
  public final long even(long max, long[] likely, double p) {
    return record(evenly(max, likely, p), max);
  }

  private static final long[] NONE = {};

  /** The next choice, evenly in {@code [0, max]} or one of {@code likely}; only at random. */
  protected long evenly(long max, long[] likely, double p) {
    return raw(max, Double.NaN);
  }

  /**
   * A choice in {@code [0, max]}, {@code max} unsigned, that when drawn at random is one of {@code
   * likely} with probability {@code p}: a domain's edge values. It is recorded as any choice is, so
   * a replay or a byte buffer reads it as {@link #choice(long)} would, and shrinking lowers it.
   */
  public final long choice(long max, long[] likely, double p) {
    return record(writing() ? written() : leaning(max, likely, p), max);
  }

  /**
   * As {@link #choice(long, long[], double)}, for a domain whose value {@code encoding} turns into
   * the choice: so fuzz puts a number the code compared with into it as that number.
   */
  public final long choice(long max, long[] likely, double p, TypedChoices.Encoding encoding) {
    long value = choice(max, likely, p);
    encodings[size - 1] = encoding;
    encoded = true;
    return value;
  }

  /** The next choice, leaning to {@code likely}; only a random source leans. */
  protected long leaning(long max, long[] likely, double p) {
    return raw(max, Double.NaN);
  }

  /** A choice of 0 or 1, 1 with probability {@code p} when drawn at random. */
  public final boolean flag(double p) {
    return record(writing() ? written() : raw(1, p), 1) == 1;
  }

  /**
   * Whether a domain draws one of its edge values this time, 1 with probability {@code p} when
   * drawn at random. Unlike a {@link #flag}, a 0 is recorded with bound 0, a choice that couldn't
   * have been anything else: so a replay, a shrinker and a byte buffer read it as a flag, but
   * {@code .exhaustively()}, which counts each choice up to its bound, never turns it, and runs
   * each of the domain's values once, by its plain path, rather than again as an edge.
   */
  public final boolean edge(double p) {
    long value = raw(1, p);
    return record(value, value) == 1;
  }

  /**
   * A choice in {@code [0, max]}, {@code max} as wide as it needs, written as 64-bit choices, the
   * most significant first. Each choice's bound is {@code max}'s own 64 bits at that place while
   * every choice before it equals {@code max}'s, else 2^64-1, so the choices' order is the index's,
   * and a replay, a shrinker or {@code .exhaustively()} works on them as on any. At random the
   * index is drawn as a whole, by the law a single choice follows, so a small index is as likely as
   * a small single choice: drawn limb by limb, the first would almost never be 0.
   */
  public final BigInteger wide(BigInteger max) {
    var maxLimbs = limbs(max, count(max));
    var drawn = wideAtRandom(max);
    var limbs = drawn == null ? null : limbs(drawn, maxLimbs.length);
    var index = BigInteger.ZERO;
    boolean onMax = true;
    for (int at = 0; at < maxLimbs.length; at++) {
      long bound = onMax ? maxLimbs[at] : -1L;
      long limb =
          record(writing() ? written() : limbs == null ? raw(bound, Double.NaN) : limbs[at], bound);
      onMax &= limb == maxLimbs[at];
      index = index.shiftLeft(64).or(new BigInteger(Long.toUnsignedString(limb)));
    }
    return index;
  }

  /**
   * At random, makes the next {@link #wide} draw under {@code max} {@code index}, written as its
   * 64-bit choices, as {@link #write} writes any.
   */
  public final void writeWide(BigInteger index, BigInteger max) {
    write(limbs(index, count(max)));
  }

  /** The index a random source draws for {@link #wide}; none for a replay or bytes. */
  protected @Nullable BigInteger wideAtRandom(BigInteger max) {
    return null;
  }

  /** How many 64-bit choices write a number up to {@code max}: at least one. */
  private static int count(BigInteger max) {
    return Math.max(1, (max.bitLength() + 63) / 64);
  }

  /** {@code value}'s {@code count} 64-bit limbs, the most significant first. */
  private static long[] limbs(BigInteger value, int count) {
    var out = new long[count];
    var rest = value;
    for (int at = count - 1; at >= 0; at--) {
      out[at] = rest.longValue();
      rest = rest.shiftRight(64);
    }
    return out;
  }

  /** Where the next choice goes: the place a draw starts, for {@link #plainly}. */
  public final int mark() {
    return size;
  }

  /**
   * Opens a span labelled {@code label} at the next choice, inside the span open now: what {@link
   * #close} ends. Choices that keep no spans give -1, which closes as nothing.
   */
  public final int open(Spans.Label label) {
    return open(label, size);
  }

  /**
   * Opens a span labelled {@code label} at {@code from}, a choice already drawn while no span
   * opened, such as the flag that said an element follows.
   */
  public final int open(Spans.Label label, int from) {
    if (!spanning) {
      return -1;
    }
    if (spans == spanLabels.length) {
      int more = Math.max(16, spans * 2);
      spanLabels = Arrays.copyOf(spanLabels, more);
      spanPlaces = Arrays.copyOf(spanPlaces, more * 3);
    }
    spanLabels[spans] = label;
    spanPlaces[spans * 3] = from;
    spanPlaces[spans * 3 + 1] = -1;
    spanPlaces[spans * 3 + 2] = innermost;
    innermost = spans;
    opened(spans, label, from);
    return spans++;
  }

  /**
   * Says that the span {@code span}, labelled {@code label}, opened at the choice {@code from}: a
   * replay with holes starts drawing afresh there if it's one of them.
   */
  void opened(int span, Spans.Label label, int from) {}

  /** Says that a span closed, so a replay drawing a hole afresh goes back to replaying. */
  void closed() {}

  /** How many spans the span {@code span} is inside. */
  final int depth(int span) {
    int depth = 0;
    for (int outer = spanPlaces[span * 3 + 2]; outer >= 0; outer = spanPlaces[outer * 3 + 2]) {
      depth++;
    }
    return depth;
  }

  /** Whether the span {@code span} has closed. */
  final boolean ended(int span) {
    return spanPlaces[span * 3 + 1] >= 0;
  }

  /**
   * Ends {@code span}, which {@link #open} gave, after the last choice drawn, and any span inside
   * it a draw cut short left open.
   */
  public final void close(int span) {
    if (span < 0) {
      return;
    }
    if (spansShared) {
      spanPlaces = spanPlaces.clone();
      spansShared = false;
    }
    for (int open = innermost; open > span; open = spanPlaces[open * 3 + 2]) {
      spanPlaces[open * 3 + 1] = size;
    }
    spanPlaces[span * 3 + 1] = size;
    innermost = spanPlaces[span * 3 + 2];
    closed();
  }

  /** The spans drawn so far; one still open ends after the last choice. */
  public final Spans spans() {
    if (spans == 0) {
      return Spans.none();
    }
    spansShared = true;
    return Spans.of(spanLabels, spanPlaces, spans, size);
  }

  /** The choices drawn from {@code from} on, each with its bound. */
  public final TypedChoices drawnSince(int from) {
    return TypedChoices.of(
        Arrays.copyOfRange(drawn, from, size), Arrays.copyOfRange(bounds, from, size));
  }

  /**
   * Says that the choices drawn from {@code from} on drew an edge, and that {@code plain} draws the
   * same value by the domain's plain path: so a shrinker can order a counterexample by its value,
   * not by the way it was found, and go on from the plain choices. An edge drawn inside this one is
   * this one's to say.
   */
  public final void plainly(int from, TypedChoices plain) {
    plainly.removeIf(inner -> inner.from() >= from);
    plainly.add(new Form(from, size, plain));
  }

  /**
   * Says that the choices drawn from {@code from} on drew, by the domain's plain path, a value that
   * is one of its edges, and that {@code edge} draws it as that edge: so a shrinker can go on from
   * there among the edges, as it would had the edge been found.
   */
  public final void asEdge(int from, TypedChoices edge) {
    asEdges.removeIf(inner -> inner.from() >= from);
    asEdges.add(new Form(from, size, edge));
  }

  /**
   * Says that the last choice drawn is a day's place, and that the next is a time on it: so a
   * shrinker can lower the day and raise the time together.
   */
  public final void timeFollows() {
    if (spanning) {
      days.add(size - 1);
    }
  }

  /**
   * The choices drawn so far, in order, each with the bound it was drawn under, and the choices
   * that draw the same values with no edge, and with each edge a plain path drew as that edge.
   */
  public final TypedChoices drawn() {
    var typed =
        TypedChoices.of(Arrays.copyOf(drawn, size), Arrays.copyOf(bounds, size))
            .withSpans(spans())
            .withDays(days.stream().mapToInt(Integer::intValue).toArray());
    var all = encoded ? typed.withEncodings(Arrays.copyOf(encodings, size)) : typed;
    if (plainly.isEmpty() && asEdges.isEmpty()) {
      return all;
    }
    return all.withForms(replaced(plainly), replaced(asEdges));
  }

  /** The choices drawn, each of {@code spans} drawn its other way; null if there are none. */
  private @Nullable TypedChoices replaced(List<Form> spans) {
    if (spans.isEmpty()) {
      return null;
    }
    var values = new long[0];
    var types = new long[0];
    int at = 0;
    for (var span : spans) {
      values = joined(values, Arrays.copyOfRange(drawn, at, span.from()), span.other().values());
      types = joined(types, Arrays.copyOfRange(bounds, at, span.from()), span.other().bounds());
      at = span.to();
    }
    values = joined(values, Arrays.copyOfRange(drawn, at, size), new long[0]);
    types = joined(types, Arrays.copyOfRange(bounds, at, size), new long[0]);
    return TypedChoices.of(values, types);
  }

  private static long[] joined(long[] first, long[] second, long[] third) {
    var out = Arrays.copyOf(first, first.length + second.length + third.length);
    System.arraycopy(second, 0, out, first.length, second.length);
    System.arraycopy(third, 0, out, first.length + second.length, third.length);
    return out;
  }

  private long record(long value, long max) {
    if (size == drawn.length) {
      drawn = Arrays.copyOf(drawn, size * 2);
      bounds = Arrays.copyOf(bounds, size * 2);
      encodings = Arrays.copyOf(encodings, size * 2);
    }
    bounds[size] = max;
    drawn[size++] = value;
    return value;
  }

  /** The next choice, at most {@code max} unsigned; {@code p} is a flag's chance of 1, else NaN. */
  protected abstract long raw(long max, double p);

  /** Choices drawn at random, biased to small ones and the largest, where bugs live. */
  public static Choices random(SplittableRandom random) {
    return new AtRandom(random);
  }

  /** Choices from a random stream: see {@link #random}. */
  private static final class AtRandom extends Choices {
    private final SplittableRandom random;

    AtRandom(SplittableRandom random) {
      this.random = random;
    }

    @Override
    protected boolean atRandom() {
      return true;
    }

    @Override
    protected int leanAtRandom(double p, int count) {
      return raw(1, p) == 1 ? random.nextInt(count) : -1;
    }

    @Override
    protected long leaning(long max, long[] likely, double p) {
      if (likely.length > 0 && random.nextDouble() < p) {
        long pick = likely[random.nextInt(likely.length)];
        if (Long.compareUnsigned(pick, max) <= 0) {
          return pick;
        }
      }
      return raw(max, Double.NaN);
    }

    /**
     * A wide index as {@link #raw} draws a single one: its largest one time in 16, else up to 3, up
     * to 255, or any, each a third of the rest.
     */
    @Override
    protected BigInteger wideAtRandom(BigInteger max) {
      int bucket = random.nextInt(16);
      if (bucket == 0) {
        return max;
      }
      var bound =
          switch (bucket % 3) {
            case 0 -> BigInteger.valueOf(3);
            case 1 -> BigInteger.valueOf(255);
            default -> max;
          };
      var most = bound.min(max);
      while (true) {
        var pick = new BigInteger(most.bitLength(), new java.util.Random(random.nextLong()));
        if (pick.compareTo(most) <= 0) {
          return pick;
        }
      }
    }

    @Override
    protected long evenly(long max, long[] likely, double p) {
      if (likely.length > 0 && random.nextDouble() < p) {
        long pick = likely[random.nextInt(likely.length)];
        if (Long.compareUnsigned(pick, max) <= 0) {
          return pick;
        }
      }
      return uniform(random, max);
    }

    @Override
    protected long raw(long max, double p) {
      if (!Double.isNaN(p)) {
        return random.nextDouble() < p ? 1 : 0;
      }
      int bucket = random.nextInt(16);
      if (bucket == 0) {
        return max;
      }
      long bound =
          switch (bucket % 3) {
            case 0 -> 3;
            case 1 -> 255;
            default -> -1L;
          };
      return uniform(random, Long.compareUnsigned(bound, max) < 0 ? bound : max);
    }
  }

  /**
   * Choices replayed from {@code prefix}, clamped to each draw's range, then all 0. What a replay
   * draws is typed afresh, by the draws that read it: a shrinker's candidate or an entry from older
   * domains may hold a value past its new bound.
   */
  public static Choices replay(TypedChoices prefix) {
    return replay(prefix, false);
  }

  /**
   * Choices replayed from {@code prefix}, as {@link #replay} replays them, that keep each draw's
   * span: what a shrinker's candidates are drawn from, so it can work on whole elements, records
   * and steps.
   */
  public static Choices spanned(TypedChoices prefix) {
    return replay(prefix, true);
  }

  private static Choices replay(TypedChoices prefix, boolean spanning) {
    return new Replay(prefix, spanning);
  }

  /** Choices read back from a prefix, then all 0. */
  private static class Replay extends Choices {
    private TypedChoices prefix;
    private int at;

    Replay(TypedChoices prefix, boolean spanning) {
      super(spanning);
      this.prefix = prefix;
    }

    /** Reads {@code next} from here on. */
    void read(TypedChoices next) {
      prefix = next;
      at = 0;
    }

    @Override
    protected long raw(long max, double p) {
      if (at >= prefix.size()) {
        return 0;
      }
      long value = prefix.value(at++);
      // the smaller of them, unsigned
      return Math.min(value ^ Long.MIN_VALUE, max ^ Long.MIN_VALUE) ^ Long.MIN_VALUE;
    }
  }

  /**
   * Choices replayed from {@code prefix}, as {@link #replay} replays them, for a run of steps that
   * a search over every state follows: it may go on past them ({@link #goOn}).
   */
  public static Choices followed(TypedChoices prefix) {
    return new Followed(prefix);
  }

  /** A replay that a search over every state follows: see {@link #followed(TypedChoices)}. */
  private static final class Followed extends Replay {
    Followed(TypedChoices prefix) {
      super(prefix, false);
    }

    @Override
    public boolean followed() {
      return true;
    }

    @Override
    public void goOn(long[] step) {
      read(
          TypedChoices.untyped(LongStream.concat(LongStream.of(1), LongStream.of(step)).toArray()));
    }
  }

  /** Whether a search over every state follows a run of steps drawn from these choices. */
  public boolean followed() {
    return false;
  }

  /**
   * Has the run that's followed read one step more once it has read those it was given: the flag
   * that says it follows, then {@code step}. Nothing where none is.
   */
  public void goOn(long[] step) {}

  /**
   * Choices replayed from {@code prefix}, as {@link #spanned} replays them, but with each of {@code
   * holes} drawn afresh where its span opens: its choices drawn at random, or each 0 where it has
   * no seed, in place of the ones it had, the replay going on after them, however many it took. So
   * the explain phase can ask whether a part of a value mattered, a list's element or a record's
   * field, with every other choice held.
   */
  public static Choices holed(TypedChoices prefix, List<Hole> holes) {
    return new Holed(prefix, holes);
  }

  /**
   * A part of a replay to draw afresh: the span labelled {@code label}, {@code depth} spans deep,
   * that opens at the replay's choice {@code from} and ends before its choice {@code to}; drawn at
   * random from {@code seed}, or as its simplest value, every choice 0, where that's null.
   *
   * @param from the replay's choice the span opens at
   * @param to the replay's choice past the span's last
   * @param label what drew the span
   * @param depth how many spans it's inside
   * @param seed the stream it's drawn from, or null for its simplest value
   */
  @Internal
  public record Hole(int from, int to, Spans.Label label, int depth, @Nullable Long seed) {
    /** This hole, drawn from {@code seed}: null for its simplest value. */
    public Hole seeded(@Nullable Long seed) {
      return new Hole(from, to, label, depth, seed);
    }
  }

  /** A replay with holes: see {@link #holed}. */
  private static final class Holed extends Choices {
    private final TypedChoices prefix;
    private final List<Hole> holes;

    /** The replay's next choice. */
    private int at;

    /** What the hole being drawn now draws from; null while replaying. */
    private @Nullable Choices fresh;

    /** The span of the hole being drawn now. */
    private int hole = -1;

    /** Where the replay goes on once the hole being drawn now ends. */
    private int resume;

    Holed(TypedChoices prefix, List<Hole> holes) {
      super(true);
      this.prefix = prefix;
      this.holes = new ArrayList<>(holes);
    }

    @Override
    void opened(int span, Spans.Label label, int from) {
      if (fresh != null) {
        return;
      }
      // the replay read `at` next, and the choice `from` is this far back from it
      int replayed = at - (mark() - from);
      for (int each = 0; each < holes.size(); each++) {
        var candidate = holes.get(each);
        if (candidate.from() == replayed
            && candidate.label() == label
            && candidate.depth() == depth(span)) {
          // drawn once: a hole of no choices ends where the next span may open
          holes.remove(each);
          var seed = candidate.seed();
          fresh = seed == null ? replay(TypedChoices.empty()) : random(new SplittableRandom(seed));
          hole = span;
          resume = candidate.to();
          return;
        }
      }
    }

    @Override
    void closed() {
      if (fresh != null && ended(hole)) {
        fresh = null;
        at = resume;
      }
    }

    @Override
    protected boolean atRandom() {
      return fresh != null && fresh.atRandom();
    }

    @Override
    protected int leanAtRandom(double p, int count) {
      return fresh != null ? fresh.leanAtRandom(p, count) : -1;
    }

    @Override
    protected long leaning(long max, long[] likely, double p) {
      return fresh != null ? fresh.leaning(max, likely, p) : raw(max, Double.NaN);
    }

    @Override
    protected long evenly(long max, long[] likely, double p) {
      return fresh != null ? fresh.evenly(max, likely, p) : raw(max, Double.NaN);
    }

    @Override
    protected @Nullable BigInteger wideAtRandom(BigInteger max) {
      return fresh != null ? fresh.wideAtRandom(max) : null;
    }

    @Override
    protected long raw(long max, double p) {
      if (fresh != null) {
        return fresh.raw(max, p);
      }
      if (at >= prefix.size()) {
        return 0;
      }
      long value = prefix.value(at++);
      return Collections.min(List.of(value, max), Long::compareUnsigned);
    }
  }

  /**
   * Choices read from bytes, as a fuzzer gives them: a flag from one byte, a choice from as many
   * bytes as its range needs, big-endian, wrapped into the range. When the bytes run out, the try
   * is discarded.
   */
  public static Choices bytes(ByteBuffer bytes) {
    return new Choices() {
      @Override
      protected long raw(long max, double p) {
        if (!Double.isNaN(p)) {
          need(1);
          return (bytes.get() & 0xff) < p * 256 ? 1 : 0;
        }
        int width = (64 - Long.numberOfLeadingZeros(max) + 7) / 8;
        need(width);
        long value = 0;
        for (int i = 0; i < width; i++) {
          value = (value << 8) | (bytes.get() & 0xff);
        }
        return max == -1L ? value : Long.remainderUnsigned(value, max + 1);
      }

      private void need(int count) {
        if (bytes.remaining() < count) {
          throw new Overrun();
        }
      }
    };
  }

  /** Uniform in {@code [0, max]}, {@code max} unsigned. */
  static long uniform(SplittableRandom random, long max) {
    if (max == -1L) {
      return random.nextLong();
    }
    if (max >= 0 && max < Long.MAX_VALUE) {
      return random.nextLong(max + 1);
    }
    while (true) {
      long value = random.nextLong();
      if (Long.compareUnsigned(value, max) <= 0) {
        return value;
      }
    }
  }
}
