package io.proptastic;

import io.proptastic.EvalBenchmark.Way;
import io.proptastic.EvalFsub.Abs;
import io.proptastic.EvalFsub.All;
import io.proptastic.EvalFsub.App;
import io.proptastic.EvalFsub.Arr;
import io.proptastic.EvalFsub.TAbs;
import io.proptastic.EvalFsub.TApp;
import io.proptastic.EvalFsub.TVar;
import io.proptastic.EvalFsub.Term;
import io.proptastic.EvalFsub.TermType;
import io.proptastic.EvalFsub.Top;
import io.proptastic.EvalFsub.Var;
import io.proptastic.EvalFsubDrawn.Head;
import io.proptastic.EvalFsubDrawn.Told;
import io.proptastic.EvalTreesDrawn.Replayed;
import io.proptastic.core.TypedChoices;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/// The simplest choices that draw a given System F term. One drawn valid is spelled under every
/// type it can be drawn at, as one term has several.
final class EvalFsubSpelled {
  private static final Comparator<List<Long>> SHORTLEX =
      Comparator.<List<Long>>comparingInt(List::size)
          .thenComparing((one, other) ->
              IntStream.range(0, one.size())
                  .map(at -> Long.compare(one.get(at), other.get(at)))
                  .filter(order -> order != 0)
                  .findFirst()
                  .orElse(0));

  private final EvalFsub.Known known = new EvalFsub.Known();

  private EvalFsubSpelled() {}

  /// The simplest choices that draw `term` by `way`, or null if none do.
  static @Nullable TypedChoices choicesOf(Way way, Term term) {
    var spelled = way == Way.ANY ? any(term) : new EvalFsubSpelled().valid(term);
    if (spelled == null) {
      return null;
    }
    var found = Replayed.of(EvalFsubDrawn.terms(way), spelled);
    return found.value().equals(term) ? found.choices() : null;
  }

  private static List<Long> any(Term term) {
    if (term instanceof Var variable) {
      return List.of(0L, (long) variable.out());
    }
    if (term instanceof Abs made) {
      return joined(List.of(1L), any(made.from()), any(made.body()));
    }
    if (term instanceof App applied) {
      return joined(List.of(2L), any(applied.function()), any(applied.argument()));
    }
    if (term instanceof TAbs made) {
      return joined(List.of(3L), any(made.bound()), any(made.body()));
    }
    var applied = (TApp) term;
    return joined(List.of(4L), any(applied.function()), any(applied.argument()));
  }

  private static List<Long> any(TermType type) {
    if (type instanceof TVar variable) {
      return List.of(1L, (long) variable.out());
    }
    if (type instanceof Arr function) {
      return joined(List.of(2L), any(function.from()), any(function.to()));
    }
    return type instanceof All whole
        ? joined(List.of(3L), any(whole.bound()), any(whole.body()))
        : List.of(0L);
  }

  private static List<Long> joined(List<Long> start, List<Long> middle, List<Long> end) {
    return Stream.of(start, middle, end).flatMap(List::stream).toList();
  }

  /// [#joined], or null where a part has no spelling.
  private static @Nullable List<Long> joinedIfAll(
      @Nullable List<Long> start, @Nullable List<Long> middle, @Nullable List<Long> end) {
    return start == null || middle == null || end == null ? null : joined(start, middle, end);
  }

  private static @Nullable List<Long> simplest(Stream<@Nullable List<Long>> ways) {
    return ways.filter(Objects::nonNull).min(SHORTLEX).orElse(null);
  }

  /// The choice that picks `one` of `options`, or null where it isn't among them.
  private static <T> @Nullable List<Long> picked(List<T> options, T one) {
    int at = options.indexOf(one);
    if (at < 0) {
      return null;
    }
    return options.size() == 1 ? List.of() : List.of((long) at);
  }

  /// The choices that draw `type`, or null where it has more levels than are drawn.
  private static @Nullable List<Long> spelled(TermType type, int binders, int levels) {
    var start = picked(EvalFsubDrawn.typeHeads(binders, levels), head(type));
    if (start == null) {
      return null;
    }
    if (type instanceof Arr function) {
      return joinedIfAll(
          start,
          spelled(function.from(), binders, levels - 1),
          spelled(function.to(), binders, levels - 1));
    }
    return type instanceof All whole
        ? joinedIfAll(
            start,
            spelled(whole.bound(), binders, levels - 1),
            spelled(whole.body(), binders + 1, levels - 1))
        : start;
  }

  /// `type` spelled as a term's part, where `told` is.
  private static @Nullable List<Long> spelled(TermType type, Told told) {
    return spelled(type, told.around().binders(), EvalFsubDrawn.TYPE_LEVELS);
  }

  private static Head head(TermType type) {
    if (type instanceof TVar variable) {
      return new Head(Head.Kind.TVAR, variable.out());
    }
    if (type instanceof Top) {
      return Head.of(Head.Kind.TOP);
    }
    return Head.of(type instanceof Arr ? Head.Kind.ARR : Head.Kind.ALL);
  }

  private static Head head(Term term) {
    if (term instanceof Var variable) {
      return new Head(Head.Kind.VAR, variable.out());
    }
    if (term instanceof Abs) {
      return Head.of(Head.Kind.ABS);
    }
    if (term instanceof TAbs) {
      return Head.of(Head.Kind.TABS);
    }
    return Head.of(term instanceof App ? Head.Kind.APP : Head.Kind.TAPP);
  }

  private @Nullable List<Long> valid(Term term) {
    var around = EvalFsubAround.nothing("");
    var least = around.typeOf(term);
    if (least == null) {
      return null;
    }
    return simplest(
        wanted(around, least.size())
            .map(type -> {
              var told = new Told(around, type, EvalFsubDrawn.LEVELS);
              return joinedIfAll(spelled(type, told), spelled(term, told), List.of());
            }));
  }

  /// Every type up to `size` that has a term in `around`.
  private Stream<TermType> wanted(EvalFsubAround around, int size) {
    return IntStream.rangeClosed(0, size)
        .boxed()
        .flatMap(each -> known.types(around.binders(), each).stream())
        .filter(around::hasTerm);
  }

  /// The simplest choices that draw `term` where it's `told` what to be, or null if none do.
  private @Nullable List<Long> spelled(Term term, Told told) {
    var least = told.around().typeOf(term);
    if (least == null || !told.around().isBelow(least, told.type())) {
      return null;
    }
    var start = picked(told.heads(), head(term));
    if (start == null || term instanceof Var) {
      return start;
    }
    if (term instanceof Abs made) {
      var from = told.type() instanceof Arr function ? function.from() : null;
      return joinedIfAll(
          start, asked(made.from(), from, told), spelled(made.body(), told.under(made.from())));
    }
    if (term instanceof TAbs made) {
      var bound = told.type() instanceof All whole ? whole.bound() : null;
      var body = spelled(made.body(), told.underBound(made.bound()));
      return joinedIfAll(start, asked(made.bound(), bound, told), body);
    }
    var rest = term instanceof App applied ? applied(applied, told) : applied((TApp) term, told);
    return joinedIfAll(start, rest, List.of());
  }

  /// An abstraction's own type spelled: nothing where it's the one `asked` for, null where another
  /// is.
  private static @Nullable List<Long> asked(TermType type, @Nullable TermType asked, Told told) {
    if (asked == null) {
      return spelled(type, told);
    }
    return type.equals(asked) ? List.of() : null;
  }

  /// The simplest choices that draw a function and its argument, and the type asked of the argument
  /// before them, which is any between its own and the one the function takes.
  private @Nullable List<Long> applied(App term, Told told) {
    var around = told.around();
    if (!(around.exposed(around.typeOf(term.function())) instanceof Arr function)) {
      return null;
    }
    return simplest(
        wanted(around, function.from().size())
            .map(from ->
                joinedIfAll(
                    spelled(from, told),
                    spelled(term.function(), told.part(new Arr(from, told.type()))),
                    spelled(term.argument(), told.part(from)))));
  }

  private @Nullable List<Long> applied(TApp term, Told told) {
    var start = spelled(term.argument(), told);
    var functions = told.functions(term.argument());
    return simplest(
        functions.stream()
            .map(whole ->
                joinedIfAll(
                    start, picked(functions, whole), spelled(term.function(), told.part(whole)))));
  }
}
