package io.proptastic;

import static io.proptastic.Proptastic.*;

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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/// System F terms drawn two ways, as a person would write them.
final class EvalFsubDrawn {
  /// The types as a person has them. A variable's number is any a `u32` holds, as Rust's is.
  sealed interface AnyType permits AnyType.AnyTop, AnyType.AnyTVar, AnyType.AnyArr, AnyType.AnyAll {
    TermType type();

    record AnyTop() implements AnyType {
      @Override
      public TermType type() {
        return new Top();
      }
    }

    record AnyTVar(long out) implements AnyType {
      @Override
      public TermType type() {
        return new TVar(EvalStlcDrawn.index(out));
      }
    }

    record AnyArr(AnyType from, AnyType to) implements AnyType {
      @Override
      public TermType type() {
        return new Arr(from.type(), to.type());
      }
    }

    record AnyAll(AnyType bound, AnyType body) implements AnyType {
      @Override
      public TermType type() {
        return new All(bound.type(), body.type());
      }
    }
  }

  /// The terms as a person has them.
  sealed interface AnyTerm
      permits AnyTerm.AnyVar, AnyTerm.AnyAbs, AnyTerm.AnyApp, AnyTerm.AnyTAbs, AnyTerm.AnyTApp {
    Term term();

    record AnyVar(long out) implements AnyTerm {
      @Override
      public Term term() {
        return new Var(EvalStlcDrawn.index(out));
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

    record AnyTAbs(AnyType bound, AnyTerm body) implements AnyTerm {
      @Override
      public Term term() {
        return new TAbs(bound.type(), body.term());
      }
    }

    record AnyTApp(AnyTerm function, AnyType argument) implements AnyTerm {
      @Override
      public Term term() {
        return new TApp(function.term(), argument.type());
      }
    }
  }

  /// How many levels a drawn type has below its top at most.
  static final int TYPE_LEVELS = 2;

  /// How many levels a drawn term has at most, counting applications, and abstractions where any
  /// term will do: a function's own are as many as its type has.
  static final int LEVELS = 5;

  private EvalFsubDrawn() {}

  static Domain<Term> terms(Way way) {
    return switch (way) {
      case ANY ->
          any(AnyTerm.class)
              .with(AnyTerm.AnyVar::out, EvalStlcDrawn.indexes())
              .with(AnyType.AnyTVar::out, EvalStlcDrawn.indexes())
              .map(AnyTerm::term);
      case VALID ->
          domain(source -> {
            var around = EvalFsubAround.nothing("");
            return source.draw(validTerm(around, wantedType(source, around)));
          });
      case BUILT -> throw new IllegalArgumentException("no term is built by inserts");
    };
  }

  /// One of `options`, the simplest first: no choice where there's one.
  private static <T> T pick(Source source, List<T> options) {
    int most = options.size() - 1;
    return options.get(most == 0 ? 0 : source.draw(integers().atLeast(0).atMost(most)));
  }

  /// What a type's or a term's top may be, with a variable's number.
  record Head(Kind kind, int number) {
    enum Kind {
      TOP,
      TVAR,
      ARR,
      ALL,
      VAR,
      ABS,
      APP,
      TABS,
      TAPP
    }

    static Head of(Kind kind) {
      return new Head(kind, 0);
    }
  }

  /// The tops a type may have under `binders` with `levels` left, the simplest first.
  static List<Head> typeHeads(int binders, int levels) {
    var heads = new ArrayList<>(List.of(Head.of(Head.Kind.TOP)));
    for (int out = 0; out < binders; out++) {
      heads.add(new Head(Head.Kind.TVAR, out));
    }
    if (levels > 0) {
      heads.add(Head.of(Head.Kind.ARR));
      heads.add(Head.of(Head.Kind.ALL));
    }
    return heads;
  }

  /// What a branch of a type is told: how many binders are around it, which its variables are all
  /// among, and how many levels are left.
  private record Room(int binders, int levels) {}

  private static Domain<TermType> validType(int binders) {
    return recursive(
        new Room(binders, TYPE_LEVELS),
        (told, inner) ->
            domain(source -> {
              var head = pick(source, typeHeads(told.binders, told.levels));
              if (head.kind == Head.Kind.TOP) {
                return new Top();
              }
              if (head.kind == Head.Kind.TVAR) {
                return new TVar(head.number);
              }
              boolean isArr = head.kind == Head.Kind.ARR;
              var same = inner.apply(new Room(told.binders, told.levels - 1));
              var one = source.draw(same);
              return isArr
                  ? new Arr(one, source.draw(same))
                  : new All(
                      one, source.draw(inner.apply(new Room(told.binders + 1, told.levels - 1))));
            }));
  }

  /// A type to ask for a term of: the widest in place of one that no term has, as nothing makes a
  /// term of a type variable's type but another variable.
  private static TermType wantedType(Source source, EvalFsubAround around) {
    var type = source.draw(validType(around.binders()));
    return around.hasTerm(type) ? type : new Top();
  }

  /// What a term is told: the binders around it, the type to be below, which has a term, and how
  /// many levels are left.
  record Told(EvalFsubAround around, TermType type, int levels) {
    /// The tops a term may have here, the simplest first.
    List<Head> heads() {
      var heads = new ArrayList<Head>();
      int vars = around.vars().size();
      for (int out = 0; out < vars; out++) {
        if (around.isBelow(around.vars().get(vars - 1 - out), type)) {
          heads.add(new Head(Head.Kind.VAR, out));
        }
      }
      // The way out where there's no variable yet.
      boolean isStuck = levels == 0 && heads.isEmpty();
      if (type instanceof Top ? levels > 0 || isStuck : isMade(Arr.class)) {
        heads.add(Head.of(Head.Kind.ABS));
      }
      if (type instanceof Top ? levels > 0 : isMade(All.class)) {
        heads.add(Head.of(Head.Kind.TABS));
      }
      if (levels > 0) {
        heads.add(Head.of(Head.Kind.APP));
        heads.add(Head.of(Head.Kind.TAPP));
      }
      return heads;
    }

    /// Whether the type is of `kind`, and an abstraction can have it.
    private boolean isMade(Class<? extends TermType> kind) {
      return kind.isInstance(type) && around.canAbstract(type);
    }

    /// What the body of an abstraction over a term of type `from` is told: the result asked for, or
    /// any where the widest type is, at one level less.
    Told under(TermType from) {
      var within = around.withVar(from);
      return type instanceof Arr function
          ? new Told(within, function.to(), levels)
          : new Told(within, new Top(), Math.max(0, levels - 1));
    }

    /// As [#under], for an abstraction over a type below `bound`.
    Told underBound(TermType bound) {
      var within = around.withBound(bound);
      return type instanceof All whole
          ? new Told(within, whole.body(), levels)
          : new Told(within, new Top(), Math.max(0, levels - 1));
    }

    /// What a part of an application is told, to be below the type `part`.
    Told part(TermType part) {
      return new Told(around, part, levels - 1);
    }

    /// The types of a function that gives this type when applied to the type `argument`: its bound
    /// the widest or the argument itself, and its result this type, or it with the function's
    /// variable wherever the argument is; only those that have a term, as the first does.
    List<TermType> functions(TermType argument) {
      var bodies = List.of(type.shifted("", 0), hidden(argument, type, 0));
      return List.of(new Top(), argument).stream()
          .distinct()
          .flatMap(bound -> bodies.stream().distinct().map(body -> (TermType) new All(bound, body)))
          .filter(around::hasTerm)
          .toList();
    }
  }

  /// `type` under one more binder, `under` binders further out, whose variable is wherever
  /// `argument` was.
  private static TermType hidden(TermType argument, TermType type, int under) {
    var deep = argument;
    for (int each = 0; each < under; each++) {
      deep = deep.shifted("", 0);
    }
    if (type.equals(deep)) {
      return new TVar(under);
    }
    if (type instanceof TVar variable) {
      return variable.shifted("", under);
    }
    if (type instanceof Arr function) {
      return new Arr(
          hidden(argument, function.from(), under), hidden(argument, function.to(), under));
    }
    return type instanceof All whole
        ? new All(hidden(argument, whole.bound(), under), hidden(argument, whole.body(), under + 1))
        : type;
  }

  /// A term of a type below `type`, which has one.
  private static Domain<Term> validTerm(EvalFsubAround around, TermType type) {
    return recursive(
        new Told(around, type, LEVELS),
        (told, inner) -> domain(source -> new Drawing(source, told, inner).term()));
  }

  /// One term being drawn, its branches from `inner`.
  private record Drawing(Source source, Told told, Function<Told, Domain<Term>> inner) {
    Term term() {
      var head = pick(source, told.heads());
      return switch (head.kind) {
        case VAR -> new Var(head.number);
        case ABS -> {
          var from = told.type instanceof Arr function ? function.from() : type();
          yield new Abs(from, branch(told.under(from)));
        }
        case TABS -> {
          var bound = told.type instanceof All whole ? whole.bound() : type();
          yield new TAbs(bound, branch(told.underBound(bound)));
        }
        case APP -> {
          var from = wantedType(source, told.around);
          var function = branch(told.part(new Arr(from, told.type)));
          yield new App(function, branch(told.part(from)));
        }
        case TAPP -> {
          var argument = type();
          var function = pick(source, told.functions(argument));
          yield new TApp(branch(told.part(function)), argument);
        }
        default -> throw new IllegalStateException("no term has the top " + head);
      };
    }

    private TermType type() {
      return source.draw(validType(told.around.binders()));
    }

    private Term branch(Told next) {
      return source.draw(inner.apply(next));
    }
  }
}
