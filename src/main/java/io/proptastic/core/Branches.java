package io.proptastic.core;

import io.proptastic.Internal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.LongUnaryOperator;
import java.util.stream.IntStream;

/**
 * A try's choices as the tree its branches make: what each branch drew itself, and the branches
 * inside it. In a flat sequence a tree's height, one lower, moves every later choice to another
 * draw; here each branch keeps its own, so the tree can change shape and stay the tree it was.
 *
 * @param parts what's drawn outside any branch, then each branch, in the order they opened
 */
@Internal
public record Branches(List<Part> parts) {
  /** Where {@link #parts} has what no branch drew. */
  static final int TOP = 0;

  /**
   * What one branch drew, or what no branch did.
   *
   * @param own the choices drawn outside the branches in it
   * @param inner the parts drawn straight inside it, in order
   */
  @Internal
  public record Part(TypedChoices own, List<Integer> inner) {}

  /** The branches of {@code choices}, by their spans. */
  static Branches of(TypedChoices choices) {
    var spans = choices.spans();
    int[] branches =
        IntStream.range(0, spans.size())
            .filter(span -> spans.label(span) == Spans.Label.BRANCH)
            .toArray();
    var inner = new ArrayList<List<Integer>>();
    inner.add(new ArrayList<>());
    int[] holder = new int[choices.size()];
    for (int part = 1; part <= branches.length; part++) {
      int span = branches[part - 1];
      inner.add(new ArrayList<>());
      inner.get(partOf(spans.parent(span), spans, branches)).add(part);
      // a branch opens after the one it's in, so the innermost is written last
      Arrays.fill(holder, spans.from(span), spans.to(span), part);
    }
    return new Branches(
        IntStream.rangeClosed(0, branches.length)
            .mapToObj(part -> new Part(own(choices, holder, part), List.copyOf(inner.get(part))))
            .toList());
  }

  /** The part whose branch holds {@code span}, itself where it is one. */
  private static int partOf(int span, Spans spans, int[] branches) {
    return IntStream.iterate(span, at -> at >= 0, spans::parent)
        .filter(at -> spans.label(at) == Spans.Label.BRANCH)
        .map(at -> Arrays.binarySearch(branches, at) + 1)
        .findFirst()
        .orElse(TOP);
  }

  private static TypedChoices own(TypedChoices choices, int[] holder, int part) {
    int[] places = IntStream.range(0, holder.length).filter(at -> holder[at] == part).toArray();
    return TypedChoices.of(
        Arrays.stream(places).mapToLong(choices::value).toArray(),
        Arrays.stream(places).mapToLong(choices::bound).toArray());
  }

  /** The part {@code part} is straight inside; {@link #TOP} for a branch in no other. */
  int outer(int part) {
    return IntStream.range(0, parts.size())
        .filter(each -> parts.get(each).inner().contains(part))
        .findFirst()
        .orElse(TOP);
  }

  /** Every branch inside {@code part}, at any depth, each before those in it. */
  List<Integer> inside(int part) {
    var all = new ArrayList<Integer>();
    for (int each : parts.get(part).inner()) {
      all.add(each);
      all.addAll(inside(each));
    }
    return all;
  }

  /** These, with {@code part}'s own choice at {@code at} changed. */
  Branches with(int part, int at, LongUnaryOperator change) {
    var own = parts.get(part).own();
    var changed = new ArrayList<>(parts);
    changed.set(
        part, new Part(own.with(at, change.applyAsLong(own.value(at))), parts.get(part).inner()));
    return new Branches(List.copyOf(changed));
  }

  /** These, with the branch {@code inner} where the branch {@code outer} was. */
  Branches replaced(int outer, int inner) {
    return new Branches(
        parts.stream()
            .map(part ->
                new Part(
                    part.own(),
                    part.inner().stream().map(each -> each == outer ? inner : each).toList()))
            .toList());
  }

  /** Whether the choice at {@code at} of {@code part} is a flag; else a number, or an edge's. */
  boolean flag(int part, int at) {
    return parts.get(part).own().bound(at) == 1;
  }

  /** Where {@code part}'s own choices have a number, one with more than two values. */
  IntStream numbers(int part) {
    var own = parts.get(part).own();
    return IntStream.range(0, own.size()).filter(at -> !isFlag(own.bound(at)));
  }

  private static boolean isFlag(long bound) {
    return Long.compareUnsigned(bound, 1) <= 0;
  }

  /**
   * Choices replayed by branch, keeping each draw's span: a branch the replay opens reads the next
   * branch inside the one it was in, and a draw the next choice there of its kind, a flag or a
   * number. What there's none left of is 0, a value's simplest.
   */
  public Choices replay() {
    return new Replay(parts);
  }

  /** See {@link #replay}. */
  private static final class Replay extends Choices {
    /**
     * A branch open now: its part, null where the tree had no such branch, and how far it's read.
     */
    private static final class Open {
      final int span;
      final Part part;
      int at;
      int branch;

      Open(int span, Part part) {
        this.span = span;
        this.part = part;
      }
    }

    private static final Part NOTHING = new Part(TypedChoices.empty(), List.of());

    private final List<Part> parts;
    private final List<Open> open = new ArrayList<>();

    Replay(List<Part> parts) {
      super(true);
      this.parts = parts;
      open.add(new Open(-1, parts.get(TOP)));
    }

    private Open innermost() {
      return open.get(open.size() - 1);
    }

    @Override
    void opened(int span, Spans.Label label, int from) {
      if (label == Spans.Label.BRANCH) {
        var in = innermost();
        var inner = in.part.inner();
        var part = in.branch < inner.size() ? parts.get(inner.get(in.branch)) : NOTHING;
        in.branch++;
        open.add(new Open(span, part));
      }
    }

    @Override
    void closed() {
      while (open.size() > 1 && ended(innermost().span)) {
        open.remove(open.size() - 1);
      }
    }

    @Override
    protected long raw(long max, double p) {
      var in = innermost();
      var own = in.part.own();
      for (int at = in.at; at < own.size(); at++) {
        if (isFlag(own.bound(at)) == isFlag(max)) {
          in.at = at + 1;
          return Collections.min(List.of(own.value(at), max), Long::compareUnsigned);
        }
      }
      return 0;
    }
  }
}
