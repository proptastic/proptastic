package io.proptastic;

import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/// Why the threads' answers fit no order of their steps, one at a time: what each thread saw, the
/// orders tried and where each stopped fitting, and which steps overlapped, so could have taken
/// effect either way round.
///
/// ```text
/// no order of the threads' steps, one at a time, gives what they saw
///   they saw:       thread 1: withdraw(1) → true
///                   thread 2: withdraw(100) → true
///   one at a time:  withdraw(100) → true, then withdraw(1) → false
///                   withdraw(1) → true,   then withdraw(100) → false
///   thread 1's withdraw(1) → true began before thread 2's withdraw(100) and ended after it
/// ```
///
/// Past [#SHOWN] orders, it shows those that got furthest and says how many more it tried.
final class NoOrder {
  /// The most orders shown. Two threads of a step each, the shape shrinking leaves most races in,
  /// have two orders, and three such threads up to six; past four, the ones that got furthest are
  /// where the threads' answers part from every order, and more of them would push the
  /// interleaving, the evidence, off the first screen.
  static final int SHOWN = 4;

  private static final String THEY_SAW = "they saw:";
  private static final String ONE_AT_A_TIME = "one at a time:";
  private static final String THREADS_LEFT = "the threads left:";
  private static final String ON_THE_MODEL = "on the model:";

  /// Why a failure on the model is no race: the threads' answers fit an order of the steps on the
  /// code, and no order on the model gives them, so that order differs from the model with no
  /// thread but one.
  private static final String NOT_A_RACE =
      "not a race: one at a time, the code gives these answers too, and the model doesn't";

  /// Said where no two steps overlapped: the threads then took them in one of the orders tried, so
  /// what differed the second time isn't the order.
  private static final String ENDED_OTHERWISE =
      ", yet run again in that order they ended otherwise: they use something outside their state,"
          + " such as what every run shares, a clock, a random number or the thread they run on";

  private final Linearizer<?> linearizer;
  private final List<Linearizer.Tried> tried;

  private NoOrder(Linearizer<?> linearizer, List<Linearizer.Tried> tried) {
    this.linearizer = linearizer;
    this.tried = tried;
  }

  /// The reason, lines no wider than `width` where they can break: `tried` is every order the
  /// search tried, else none, when the closest order alone is shown.
  static String said(
      Linearizer<?> linearizer,
      Linearizer.Closest closest,
      List<Linearizer.Tried> tried,
      int width) {
    var orders = tried.isEmpty() ? List.of(asTried(linearizer, closest)) : tried;
    return new NoOrder(linearizer, orders).lines(closest, width);
  }

  /// The closest order the search came to, as one it tried.
  private static Linearizer.Tried asTried(Linearizer<?> linearizer, Linearizer.Closest closest) {
    var call = closest.call();
    var stopped =
        call == null
            ? closest.got()
            : Show.anywhere().value(linearizer.shown(call)) + " → " + closest.got();
    return new Linearizer.Tried(closest.fitted(), stopped, call == null);
  }

  private String lines(Linearizer.Closest closest, int width) {
    boolean ended = shown().stream().anyMatch(Linearizer.Tried::ended);
    int key = (ended ? THREADS_LEFT : ONE_AT_A_TIME).length() + 2;
    var lines = new ArrayList<String>();
    boolean onModel = linearizer.onModel();
    lines.add(
        onModel
            ? "no order of the steps, one at a time on the model, gives what they saw"
            : "no order of the threads' steps, one at a time, gives what they saw");
    lines.addAll(keyed(THEY_SAW, sawByThread(), key));
    lines.addAll(keyed(onModel ? ON_THE_MODEL : ONE_AT_A_TIME, orders(width - 2 - key), key));
    if (ended) {
      lines.addAll(keyed(THREADS_LEFT, List.of(linearizer.shared().orElse("")), key));
    }
    lines.addAll(onModel ? List.of("  " + NOT_A_RACE) : wrapped(overlap(closest), width));
    return String.join("\n", lines);
  }

  /// `values` under `label`: the first beside it, the rest below, lined up.
  private static List<String> keyed(String label, List<String> values, int key) {
    var lines = new ArrayList<String>();
    for (int i = 0; i < values.size(); i++) {
      var before = i == 0 ? label : "";
      lines.add("  " + before + " ".repeat(key - before.length()) + values.get(i));
    }
    return lines;
  }

  /// `thread 1: withdraw(1) → true`: each thread's steps as they ended, in its order.
  private List<String> sawByThread() {
    return linearizer.calls().stream()
        .sorted(Comparator.comparingInt(Schedule.Call::start))
        .collect(
            Collectors.groupingBy(
                Schedule.Call::thread,
                java.util.TreeMap::new,
                Collectors.mapping(linearizer::said, Collectors.joining(", "))))
        .entrySet()
        .stream()
        .map(saw -> took(saw.getKey()) + saw.getValue())
        .toList();
  }

  /// `thread 1: `, or `first: ` for the steps before the threads.
  private static String took(int thread) {
    return thread == Schedule.Call.FIRST ? "first: " : Plain.format("thread %d: ", thread + 1);
  }

  /// The orders shown: those that got furthest first, as the search tried them among equals.
  private List<Linearizer.Tried> shown() {
    return tried.stream()
        .sorted(
            Comparator.comparingInt((Linearizer.Tried order) -> order.fitted().size()).reversed())
        .limit(SHOWN)
        .toList();
  }

  /// A part of an order's line, and what goes before it: `then`, or a space.
  private record Piece(String before, String text) {}

  /// Each order shown on a line, its steps joined by `then` and lined up in columns, then how many
  /// more were tried, when some aren't shown. When a line passes `room`, none is lined up, and each
  /// breaks before a `then`, its next lines two spaces further in.
  private List<String> orders(int room) {
    var rows = shown().stream().map(NoOrder::pieces).toList();
    var lines = new ArrayList<>(aligned(rows));
    if (lines.stream().anyMatch(line -> line.length() > room)) {
      lines.clear();
      rows.forEach(row -> lines.addAll(broken(row, room)));
    }
    int more = tried.size() - rows.size();
    if (more > 0) {
      lines.add(
          Plain.format("%,d more %s tried, none further", more, more == 1 ? "order" : "orders"));
    }
    return lines;
  }

  /// An order's parts: each step that fitted as it ended, then the step that didn't, or how the
  /// state ended when every step fitted.
  private static List<Piece> pieces(Linearizer.Tried order) {
    var pieces = new ArrayList<Piece>();
    var fitted = order.fitted();
    for (int i = 0; i < fitted.size(); i++) {
      pieces.add(new Piece(i == 0 ? "" : " then ", fitted.get(i) + ","));
    }
    if (!order.ended()) {
      pieces.add(new Piece(fitted.isEmpty() ? "" : " then ", order.stopped()));
    } else if (fitted.isEmpty()) {
      pieces.add(new Piece("", "the state ends as " + order.stopped()));
    } else {
      pieces.add(new Piece(" ", "and the state ends as " + order.stopped()));
    }
    return pieces;
  }

  /// Each row on a line, a part padded to the widest in its column of those with more after.
  private static List<String> aligned(List<List<Piece>> rows) {
    var widths = new ArrayList<Integer>();
    for (var row : rows) {
      for (int column = 0; column < row.size() - 1; column++) {
        int width = row.get(column).text().length();
        if (column == widths.size()) {
          widths.add(width);
        } else {
          widths.set(column, Math.max(widths.get(column), width));
        }
      }
    }
    return rows.stream().map(row -> padded(row, widths)).toList();
  }

  private static String padded(List<Piece> row, List<Integer> widths) {
    var line = new StringBuilder();
    for (int column = 0; column < row.size(); column++) {
      var piece = row.get(column);
      line.append(piece.before()).append(piece.text());
      if (column < row.size() - 1) {
        line.append(" ".repeat(widths.get(column) - piece.text().length()));
      }
    }
    return line.toString();
  }

  /// A row broken into lines of at most `room`, where it can be: before a part.
  private static List<String> broken(List<Piece> row, int room) {
    var lines = new ArrayList<String>();
    var line = new StringBuilder();
    for (var piece : row) {
      if (line.length() > 0
          && line.length() + piece.before().length() + piece.text().length() > room) {
        lines.add(line.toString());
        var word = piece.before().strip();
        line = new StringBuilder("  ").append(word.isEmpty() ? "" : word + " ");
      } else {
        line.append(piece.before());
      }
      line.append(piece.text());
    }
    lines.add(line.toString());
    return lines;
  }

  /// Which steps overlapped: one that began before another and ended after it, else one that began
  /// first and ended while the other ran; the step that stopped fitting first, when there is one.
  /// Where none did, why they still fit no order; but for an invariant one broke partway, as the
  /// threads' invariants are checked only once every step is done.
  private String overlap(Linearizer.Closest closest) {
    var focus = closest.call();
    var calls = linearizer.calls();
    var pairs = new ArrayList<Schedule.Call[]>();
    if (focus != null) {
      calls.forEach(other -> pairs.add(new Schedule.Call[] {focus, other}));
    }
    calls.forEach(one -> calls.forEach(other -> pairs.add(new Schedule.Call[] {one, other})));
    return around(pairs)
        .map(pair -> sentence(pair[0], pair[1], "ended after it"))
        .or(() -> across(pairs).map(pair -> sentence(pair[0], pair[1], "ended while it ran")))
        .orElse(
            "no two of the threads' steps overlapped"
                + (closest.invariant() == null ? ENDED_OTHERWISE : ""));
  }

  /// The first pair, either way round, where one began before the other and ended after it.
  private static Optional<Schedule.Call[]> around(List<Schedule.Call[]> pairs) {
    for (var pair : pairs) {
      for (var outer : List.of(pair, new Schedule.Call[] {pair[1], pair[0]})) {
        if (outer[0].start() < outer[1].start() && outer[1].end() < outer[0].end()) {
          return Optional.of(outer);
        }
      }
    }
    return Optional.empty();
  }

  /// The first pair, either way round, where one began first and ended while the other ran.
  private static Optional<Schedule.Call[]> across(List<Schedule.Call[]> pairs) {
    for (var pair : pairs) {
      for (var first : List.of(pair, new Schedule.Call[] {pair[1], pair[0]})) {
        if (first[0].start() < first[1].start() && first[1].start() < first[0].end()) {
          return Optional.of(first);
        }
      }
    }
    return Optional.empty();
  }

  /// `thread 1's withdraw(1) → true began before thread 2's withdraw(100) and …`.
  private String sentence(Schedule.Call first, Schedule.Call second, String how) {
    return Plain.format(
        "thread %d's %s began before thread %d's %s and %s",
        first.thread() + 1,
        numbered(first, linearizer.said(first)),
        second.thread() + 1,
        numbered(second, Show.anywhere().value(linearizer.shown(second))),
        how);
  }

  /// `shown`, then which of its thread's steps `call` is when the thread took more.
  private String numbered(Schedule.Call call, String shown) {
    var ownThread =
        linearizer.calls().stream()
            .filter(other -> other.thread() == call.thread())
            .sorted(Comparator.comparingInt(Schedule.Call::start))
            .toList();
    return ownThread.size() == 1
        ? shown
        : Plain.format("%s (step %d)", shown, ownThread.indexOf(call) + 1);
  }

  /// `sentence` two spaces in: broken before its last `and` when it's too wide, or between words
  /// where it has none.
  private static List<String> wrapped(String sentence, int width) {
    int and = sentence.lastIndexOf(" and ended ");
    if (2 + sentence.length() <= width) {
      return List.of("  " + sentence);
    }
    return and < 0
        ? folded(sentence, width)
        : List.of("  " + sentence.substring(0, and), "  " + sentence.substring(and + 1));
  }

  /// `sentence` in lines of at most `width`, two spaces in; a word wider than that has its own.
  private static List<String> folded(String sentence, int width) {
    var lines = new ArrayList<String>();
    var line = new StringBuilder(" ");
    for (var word : sentence.split(" ", -1)) {
      if (line.length() > 1 && line.length() + 1 + word.length() > width) {
        lines.add(line.toString());
        line = new StringBuilder(" ");
      }
      line.append(' ').append(word);
    }
    lines.add(line.toString());
    return lines;
  }
}
