package io.proptastic;

import static io.proptastic.Proptastic.*;

import io.proptastic.EvalBenchmark.Way;
import io.proptastic.EvalStlc.Abs;
import io.proptastic.EvalStlc.App;
import io.proptastic.EvalStlc.Bool;
import io.proptastic.EvalStlc.Constant;
import io.proptastic.EvalStlc.Fun;
import io.proptastic.EvalStlc.Term;
import io.proptastic.EvalStlc.TermType;
import io.proptastic.EvalStlc.Var;
import io.proptastic.EvalTreesDrawn.Replayed;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// Lambda terms drawn two ways, as a person would write them, and the choices that draw a given
/// one.
final class EvalStlcDrawn {
  /// The types as a person has them.
  sealed interface AnyType permits AnyType.AnyBool, AnyType.AnyFun {
    TermType type();

    record AnyBool() implements AnyType {
      @Override
      public TermType type() {
        return new Bool();
      }
    }

    record AnyFun(AnyType from, AnyType to) implements AnyType {
      @Override
      public TermType type() {
        return new Fun(from.type(), to.type());
      }
    }
  }

  /// The terms as a person has them. A variable's number is any a `u32` holds, as Rust's is.
  sealed interface AnyTerm
      permits AnyTerm.AnyVar, AnyTerm.AnyConstant, AnyTerm.AnyAbs, AnyTerm.AnyApp {
    Term term();

    record AnyVar(long out) implements AnyTerm {
      @Override
      public Term term() {
        return new Var(index(out));
      }
    }

    record AnyConstant(boolean isTrue) implements AnyTerm {
      @Override
      public Term term() {
        return new Constant(isTrue);
      }
    }

    record AnyAbs(AnyType from, AnyTerm body) implements AnyTerm {
      @Override
      public Term term() {
        return new Abs(from.type(), body.term());
      }
    }

    record AnyApp(AnyTerm function, AnyTerm argument) implements AnyTerm {
      @Override
      public Term term() {
        return new App(function.term(), argument.term());
      }
    }
  }

  /// How many levels of functions a drawn type has at most, and how likely each goes on.
  private static final int TYPE_LEVELS = 3;

  private static final double TYPE_GROWS = 0.4;

  /// How many applications inside one another a drawn term has at most.
  private static final int LEVELS = 4;

  private EvalStlcDrawn() {}

  /// The numbers a variable drawn by its type may have.
  static LongDomain indexes() {
    return longs().atLeast(0).atMost(0xFFFF_FFFFL);
  }

  /// One past an `int` is bound by nothing, as the most an `int` holds isn't either.
  static int index(long out) {
    return (int) Math.min(out, Integer.MAX_VALUE);
  }

  static Domain<Term> terms(Way way) {
    return switch (way) {
      case ANY -> any(AnyTerm.class).with(AnyTerm.AnyVar::out, indexes()).map(AnyTerm::term);
      case VALID -> domain(source -> source.draw(validTerm(source.draw(validType()))));
      case BUILT -> throw new IllegalArgumentException("no term is built by inserts");
    };
  }

  /// A type, each branch told how many levels are left.
  private static Domain<TermType> validType() {
    return recursive(
        TYPE_LEVELS,
        (levels, inner) ->
            domain(source -> {
              if (levels == 0 || !source.flag(TYPE_GROWS)) {
                return new Bool();
              }
              var from = source.draw(inner.apply(levels - 1));
              return new Fun(from, source.draw(inner.apply(levels - 1)));
            }));
  }

  /// What a term's top may be: `n` is a variable's number, or a boolean's.
  private record Top(Kind kind, int number) {
    enum Kind {
      VAR,
      CONSTANT,
      ABS,
      APP
    }

    static Top of(Term term) {
      if (term instanceof Var variable) {
        return new Top(Kind.VAR, variable.out());
      }
      if (term instanceof Constant constant) {
        return new Top(Kind.CONSTANT, constant.isTrue() ? 1 : 0);
      }
      return new Top(term instanceof Abs ? Kind.ABS : Kind.APP, 0);
    }
  }

  /// What a term is told: the types of the binders around it, the type to have, and how many levels
  /// are left.
  private record Told(List<TermType> around, TermType type, int levels) {
    /// The tops a term may have here, the simplest first.
    List<Top> tops() {
      var tops = new ArrayList<Top>();
      for (int out = 0; out < around.size(); out++) {
        if (around.get(around.size() - 1 - out).equals(type)) {
          tops.add(new Top(Top.Kind.VAR, out));
        }
      }
      if (type instanceof Fun) {
        tops.add(new Top(Top.Kind.ABS, 0));
      } else {
        tops.add(new Top(Top.Kind.CONSTANT, 0));
        tops.add(new Top(Top.Kind.CONSTANT, 1));
      }
      if (levels > 0) {
        tops.add(new Top(Top.Kind.APP, 0));
      }
      return tops;
    }

    /// What the body of an abstraction of type `whole` is told.
    Told body(Fun whole) {
      var within = new ArrayList<>(around);
      within.add(whole.from());
      return new Told(within, whole.to(), levels);
    }

    /// What a part of an application is told, to have the type `part`.
    Told part(TermType part) {
      return new Told(around, part, levels - 1);
    }
  }

  /// A term of type `type`.
  private static Domain<Term> validTerm(TermType type) {
    return recursive(
        new Told(List.of(), type, LEVELS),
        (told, inner) ->
            domain(source -> {
              var tops = told.tops();
              var top = tops.get(source.draw(integers().atLeast(0).atMost(tops.size() - 1)));
              return switch (top.kind) {
                case VAR -> new Var(top.number);
                case CONSTANT -> new Constant(top.number == 1);
                case ABS -> {
                  var whole = (Fun) told.type;
                  yield new Abs(whole.from(), source.draw(inner.apply(told.body(whole))));
                }
                case APP -> {
                  var from = source.draw(validType());
                  var function = source.draw(inner.apply(told.part(new Fun(from, told.type))));
                  yield new App(function, source.draw(inner.apply(told.part(from))));
                }
              };
            }));
  }

  /// The choices that draw `term` by `way`, or null if none do: there's one run of them at most.
  static @Nullable TypedChoices choicesOf(Way way, Term term) {
    var spelled = new ArrayList<Long>();
    if (way == Way.ANY) {
      anySpelled(term, spelled);
    } else {
      var type = term.type();
      if (type == null
          || !typeSpelled(type, TYPE_LEVELS, spelled)
          || !validSpelled(term, new Told(List.of(), type, LEVELS), spelled)) {
        return null;
      }
    }
    var found = Replayed.of(terms(way), spelled);
    return found.value().equals(term) ? found.choices() : null;
  }

  private static void anySpelled(Term term, List<Long> spelled) {
    if (term instanceof Var variable) {
      spelled.addAll(List.of(0L, (long) variable.out()));
    } else if (term instanceof Constant constant) {
      spelled.addAll(List.of(1L, constant.isTrue() ? 1L : 0L));
    } else if (term instanceof Abs made) {
      spelled.add(2L);
      anySpelled(made.from(), spelled);
      anySpelled(made.body(), spelled);
    } else if (term instanceof App applied) {
      spelled.add(3L);
      anySpelled(applied.function(), spelled);
      anySpelled(applied.argument(), spelled);
    }
  }

  private static void anySpelled(TermType type, List<Long> spelled) {
    spelled.add(type instanceof Fun ? 1L : 0L);
    if (type instanceof Fun function) {
      anySpelled(function.from(), spelled);
      anySpelled(function.to(), spelled);
    }
  }

  /// Spells `type`: whether it has no more levels than are drawn.
  private static boolean typeSpelled(TermType type, int levels, List<Long> spelled) {
    if (type instanceof Fun function) {
      spelled.add(1L);
      return levels > 0
          && typeSpelled(function.from(), levels - 1, spelled)
          && typeSpelled(function.to(), levels - 1, spelled);
    }
    // At the last level there's no choice.
    if (levels > 0) {
      spelled.add(0L);
    }
    return true;
  }

  /// Spells `term`, which is `told` its type: whether it has no more levels than are drawn.
  private static boolean validSpelled(Term term, Told told, List<Long> spelled) {
    int at = told.tops().indexOf(Top.of(term));
    if (at < 0) {
      return false;
    }
    spelled.add((long) at);
    if (term instanceof Abs made && told.type instanceof Fun whole) {
      return validSpelled(made.body(), told.body(whole), spelled);
    }
    if (term instanceof App applied) {
      var from = applied.argument().typeIn(new ArrayList<>(told.around));
      return from != null
          && typeSpelled(from, TYPE_LEVELS, spelled)
          && validSpelled(applied.function(), told.part(new Fun(from, told.type)), spelled)
          && validSpelled(applied.argument(), told.part(from), spelled);
    }
    return true;
  }
}
