package io.proptastic.core;

import io.proptastic.Internal;
import java.util.Locale;
import java.util.Set;

/**
 * Where each draw starts and ends in a choice sequence, nested as the draws were: a list's span
 * holds its elements' spans, a record's its fields', a step's its flag, its pick and its arguments.
 * So a shrinker can work on a whole element or step, wherever its choices are, not only on runs of
 * choices it guesses at.
 *
 * <p>Spans are kept in the order they open, so a span comes before every span inside it. Each is a
 * label, the choices {@code [from, to)} it holds and the span it's inside. A shrinker's replay
 * works them out again from the draws that read the choices, so no file keeps them, and a random
 * try, which no one reads them from, keeps none.
 */
@Internal
public final class Spans {
  /** What a span holds: one kind of draw. The contract's {@code spans.labels}, in order. */
  @Internal
  public enum Label {
    /** One of a property's draws. */
    DRAW,
    /** A list, from its first choice to the flag that ends it. */
    LIST,
    /** A set, as a list. */
    SET,
    /** A map, as a list of entries. */
    MAP,
    /** A string, as a list of characters. */
    STRING,
    /** A byte string, as a list of bytes. */
    BYTES,
    /** One element of a list, a set, a string or a byte string: its flag, if any, and its value. */
    ELEMENT,
    /** One entry of a map: its flag, if any, its key and its value. */
    ENTRY,
    /** A record, or a value made from several draws: its fields. */
    RECORD,
    /** One field of a record. */
    FIELD,
    /** A pick of {@code oneOf}, a sealed type's subtypes among them: the pick and its value. */
    VARIANT,
    /** An optional value: its flag and the value, if any. */
    OPTIONAL,
    /** A stateful test's steps, from the first flag to the one that ends them. */
    STEPS,
    /** One step: its flag, its pick and its arguments. */
    STEP,
    /** One argument of a step. */
    ARGUMENT,
    /** A filter, or {@code excluding} by rejection: every value it drew. */
    FILTER,
    /** One value a filter drew, kept or not. */
    ATTEMPT,
    /** A recursive value, or a branch of one: all it draws, its own branches among it. */
    BRANCH;

    /** The label as the contract and the span text write it: {@code element}. */
    public String word() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  private static final Spans NONE = new Spans(new Label[0], new int[0], 0, 0);

  private final Label[] labels;

  /**
   * Each span's first choice, the place past its last, -1 if a draw left it open, and the span it's
   * inside, by threes. Only the first {@link #count} are these spans'; the arrays are {@link
   * Choices}'s own, which copies them before it writes again.
   */
  private final int[] places;

  private final int count;

  /** The place past the last choice drawn, where a span left open ends. */
  private final int end;

  private Spans(Label[] labels, int[] places, int count, int end) {
    this.labels = labels;
    this.places = places;
    this.count = count;
    this.end = end;
  }

  /** No spans: choices whose draws aren't known, as a test writes them by hand. */
  public static Spans none() {
    return NONE;
  }

  /**
   * The first {@code count} spans of {@link Choices}'s arrays, which it won't write again, each
   * still open ending at {@code end}, past the last choice drawn.
   */
  static Spans of(Label[] labels, int[] places, int count, int end) {
    return new Spans(labels, places, count, end);
  }

  /** How many spans there are. */
  public int size() {
    return count;
  }

  /** What drew the span at {@code span}: its domain's label. */
  public Label label(int span) {
    return labels[span];
  }

  /** The place of the span's first choice. */
  public int from(int span) {
    return places[span * 3];
  }

  /** The place just past the span's last choice: {@link #from} when it holds none. */
  public int to(int span) {
    int to = places[span * 3 + 1];
    return to < 0 ? end : to;
  }

  /** How many choices the span holds. */
  public int length(int span) {
    return to(span) - from(span);
  }

  /** The span {@code span} is inside; -1 for one at the top. */
  public int parent(int span) {
    return places[span * 3 + 2];
  }

  /** How many spans {@code span} is inside: 0 for one at the top. */
  public int depth(int span) {
    int depth = 0;
    for (int outer = parent(span); outer >= 0; outer = parent(outer)) {
      depth++;
    }
    return depth;
  }

  /**
   * The innermost span labelled one of {@code kinds} that holds the choice at {@code at}; -1 if
   * none does.
   */
  public int innermost(int at, Set<Label> kinds) {
    for (int span = count - 1; span >= 0; span--) {
      if (from(span) <= at && at < to(span) && kinds.contains(labels[span])) {
        return span;
      }
    }
    return -1;
  }

  /**
   * As the contract writes a span tree: each span its label and {@code [from,to)}, the spans inside
   * it in braces, siblings apart by one space. {@code draw[0,5){list[0,5){element[0,2)
   * element[2,4)}}} is {@code lists(integers())} drawing two elements; no spans is the empty text.
   */
  public String text() {
    var out = new StringBuilder();
    int span = 0;
    while (span < count) {
      if (out.length() > 0) {
        out.append(' ');
      }
      span = write(out, span);
    }
    return out.toString();
  }

  /**
   * Writes {@code span} and the spans inside it, which follow it, as they opened after it: the
   * place past them.
   */
  private int write(StringBuilder out, int span) {
    out.append(label(span).word())
        .append('[')
        .append(from(span))
        .append(',')
        .append(to(span))
        .append(')');
    int inner = span + 1;
    if (inner < count && parent(inner) == span) {
      out.append('{');
      while (inner < count && parent(inner) == span) {
        if (inner > span + 1) {
          out.append(' ');
        }
        inner = write(out, inner);
      }
      out.append('}');
    }
    return inner;
  }

  @Override
  public String toString() {
    return text();
  }
}
