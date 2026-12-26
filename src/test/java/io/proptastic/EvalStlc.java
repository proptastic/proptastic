package io.proptastic;

import io.proptastic.EvalDistance.Labelled;
import io.proptastic.EvalStlc.Term;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/// The simply typed lambda calculus with booleans, its variables counted from the nearest binder:
/// its terms, their types and how one reduces, from textbook definitions, each bug worked out from
/// its name and the answer the paper prints.
final class EvalStlc implements EvalBenchmark<Term> {
  /// The most steps `MultiPreserve` takes, and the largest term it takes another from: a step can
  /// double a term.
  static final int STEPS = 40;

  static final int LARGEST = 1_000;

  sealed interface TermType extends EvalDistance.Labels permits Bool, Fun {
    int size();

    /// The type next in `words`.
    static TermType read(EvalWords words) {
      var word = words.take();
      return switch (word) {
        case "TBool" -> new Bool();
        case "TFun" -> new Fun(read(words), read(words));
        default -> throw new IllegalArgumentException("no type is " + word);
      };
    }
  }

  record Bool() implements TermType {
    @Override
    public int size() {
      return 0;
    }

    @Override
    public void label(Labelled all) {
      all.leaf("TBool");
    }

    @Override
    public String toString() {
      return "(TBool)";
    }
  }

  record Fun(TermType from, TermType to) implements TermType {
    @Override
    public int size() {
      return 1 + from.size() + to.size();
    }

    @Override
    public void label(Labelled all) {
      all.word(
          "TFun",
          () -> {
            from.label(all);
            to.label(all);
          });
    }

    @Override
    public String toString() {
      return "(TFun " + from + " " + to + ")";
    }
  }

  /// A term, printed as the paper prints one: `(App (Abs (TBool) (Var 0)) (Bool #f))`.
  sealed interface Term extends EvalDistance.Labels permits Var, Constant, Abs, App {
    /// 1 for each part that has parts, and each number, as a tree's size.
    int size();

    /// Its type where `around` are the types of the binders around it, the nearest last, or null if
    /// it has none.
    @Nullable TermType typeIn(List<TermType> around);

    /// This with each variable bound `from` binders out or further moved `by` more.
    Term shifted(String bug, int from, int by);

    /// This with `with` in place of the variable `at`.
    Term replaced(String bug, int at, Term with);

    /// One step on: the leftmost, outermost application of an abstraction, under binders too, as
    /// the printed answers need. Null where there's none.
    @Nullable Term step(String bug);

    /// Its type with nothing around it, or null if it has none.
    default @Nullable TermType type() {
      return typeIn(new ArrayList<>());
    }

    /// The term the paper prints as `text`.
    static Term read(String text) {
      var words = EvalWords.grouped(text);
      var term = read(words);
      words.end();
      return term;
    }

    private static Term read(EvalWords words) {
      var word = words.take();
      return switch (word) {
        case "Var" -> new Var(words.number());
        case "Bool" -> new Constant(words.take().equals("#t"));
        case "Abs" -> new Abs(TermType.read(words), read(words));
        case "App" -> new App(read(words), read(words));
        default -> throw new IllegalArgumentException("no term is " + word);
      };
    }
  }

  /// A variable, `out` binders between it and its own: below 0 only where a bug made it so.
  record Var(int out) implements Term {
    @Override
    public int size() {
      return 1 + Math.abs(out);
    }

    @Override
    public @Nullable TermType typeIn(List<TermType> around) {
      return out < 0 || out >= around.size() ? null : around.get(around.size() - 1 - out);
    }

    @Override
    public Term shifted(String bug, int from, int by) {
      boolean stays =
          switch (bug) {
            case "shift_var_none" -> true;
            case "shift_var_all" -> false;
            case "shift_var_leq" -> out <= from;
            default -> out < from;
          };
      return stays ? this : new Var(out + by);
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      boolean isIt =
          switch (bug) {
            case "subst_var_all" -> true;
            case "subst_var_none" -> false;
            default -> out == at;
          };
      return isIt ? with : this;
    }

    @Override
    public @Nullable Term step(String bug) {
      return null;
    }

    @Override
    public void label(Labelled all) {
      all.word("Var", () -> all.leaf(out));
    }

    @Override
    public String toString() {
      return "(Var " + out + ")";
    }
  }

  /// True or false.
  record Constant(boolean isTrue) implements Term {
    @Override
    public int size() {
      return isTrue ? 2 : 1;
    }

    @Override
    public TermType typeIn(List<TermType> around) {
      return new Bool();
    }

    @Override
    public Term shifted(String bug, int from, int by) {
      return this;
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      return this;
    }

    @Override
    public @Nullable Term step(String bug) {
      return null;
    }

    @Override
    public void label(Labelled all) {
      all.word("Bool", () -> all.leaf(isTrue ? 1 : 0));
    }

    @Override
    public String toString() {
      return isTrue ? "(Bool #t)" : "(Bool #f)";
    }
  }

  record Abs(TermType from, Term body) implements Term {
    @Override
    public int size() {
      return 1 + from.size() + body.size();
    }

    @Override
    public @Nullable TermType typeIn(List<TermType> around) {
      around.add(from);
      var to = body.typeIn(around);
      around.remove(around.size() - 1);
      return to == null ? null : new Fun(from, to);
    }

    @Override
    public Term shifted(String bug, int start, int by) {
      int within = bug.equals("shift_abs_no_incr") ? start : start + 1;
      return new Abs(from, body.shifted(bug, within, by));
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      var moved = bug.equals("subst_abs_no_shift") ? with : with.shifted(bug, 0, 1);
      int within = bug.equals("subst_abs_no_incr") ? at : at + 1;
      return new Abs(from, body.replaced(bug, within, moved));
    }

    /// The body given `argument`: moved in under the binder, put in, and the whole moved back out,
    /// as the binder goes.
    Term applied(String bug, Term argument) {
      return switch (bug) {
        // Neither move: the printed answer passes where only the first is left out.
        case "substTop_no_shift" -> body.replaced(bug, 0, argument);
        case "substTop_no_shift_back" -> body.replaced(bug, 0, argument.shifted(bug, 0, 1));
        default -> body.replaced(bug, 0, argument.shifted(bug, 0, 1)).shifted(bug, 0, -1);
      };
    }

    @Override
    public @Nullable Term step(String bug) {
      var next = body.step(bug);
      return next == null ? null : new Abs(from, next);
    }

    @Override
    public void label(Labelled all) {
      all.word(
          "Abs",
          () -> {
            from.label(all);
            body.label(all);
          });
    }

    @Override
    public String toString() {
      return "(Abs " + from + " " + body + ")";
    }
  }

  record App(Term function, Term argument) implements Term {
    @Override
    public int size() {
      return 1 + function.size() + argument.size();
    }

    @Override
    public @Nullable TermType typeIn(List<TermType> around) {
      return function.typeIn(around) instanceof Fun whole
              && whole.from.equals(argument.typeIn(around))
          ? whole.to
          : null;
    }

    @Override
    public Term shifted(String bug, int from, int by) {
      return new App(function.shifted(bug, from, by), argument.shifted(bug, from, by));
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      return new App(function.replaced(bug, at, with), argument.replaced(bug, at, with));
    }

    @Override
    public @Nullable Term step(String bug) {
      if (function instanceof Abs made) {
        return made.applied(bug, argument);
      }
      var left = function.step(bug);
      if (left != null) {
        return new App(left, argument);
      }
      var right = argument.step(bug);
      return right == null ? null : new App(function, right);
    }

    @Override
    public void label(Labelled all) {
      all.word(
          "App",
          () -> {
            function.label(all);
            argument.label(all);
          });
    }

    @Override
    public String toString() {
      return "(App " + function + " " + argument + ")";
    }
  }

  /// Where terms of a size are kept: under how many binders.
  private record Place(int binders, int size) {}

  /// Every term of each size under each number of binders, kept, as larger ones hold them.
  private final Map<Place, List<Term>> known = new HashMap<>();

  private final List<Task<Term>> tasks = EvalBenchmark.read("stlc.txt", Term::read);

  @Override
  public String name() {
    return "stlc";
  }

  @Override
  public List<Task<Term>> tasks() {
    return tasks;
  }

  @Override
  public Domain<Term> inputs(Way way, Task<Term> task) {
    return EvalStlcDrawn.terms(way);
  }

  @Override
  public @Nullable TypedChoices choicesOf(Way way, Term term) {
    return EvalStlcDrawn.choicesOf(way, term);
  }

  @Override
  public boolean valid(Task<Term> task, Term term) {
    return term.type() != null;
  }

  /// Reducing a term keeps its type: by one step, or by as many as there are.
  @Override
  public boolean holds(Task<Term> task, Term term) {
    var reduced = term;
    for (int step = steps(task); step > 0 && reduced.size() <= LARGEST; step--) {
      var next = reduced.step(task.bug());
      if (next == null) {
        break;
      }
      reduced = next;
    }
    var type = term.type();
    return type != null && type.equals(reduced.type());
  }

  /// How many steps `task`'s property takes at most.
  static int steps(Task<?> task) {
    return switch (task.property()) {
      case "SinglePreserve" -> 1;
      case "MultiPreserve" -> STEPS;
      default -> throw new IllegalArgumentException("no property is " + task.property());
    };
  }

  @Override
  public int size(Term term) {
    return term.size();
  }

  @Override
  public List<Term> failures(Task<Term> task, int size) {
    return of(0, size).stream().filter(term -> fails(task, term)).toList();
  }

  private List<Term> of(int binders, int size) {
    var place = new Place(binders, size);
    var kept = known.get(place);
    if (kept != null) {
      return kept;
    }
    var terms = new ArrayList<Term>();
    if (size > 0 && size <= binders) {
      terms.add(new Var(size - 1));
    }
    if (size == 1 || size == 2) {
      terms.add(new Constant(size == 2));
    }
    for (int part = 0; part < size; part++) {
      var bodies = of(binders + 1, size - 1 - part);
      types(part).forEach(from -> bodies.forEach(body -> terms.add(new Abs(from, body))));
      var arguments = of(binders, size - 1 - part);
      of(binders, part)
          .forEach(
              function -> arguments.forEach(argument -> terms.add(new App(function, argument))));
    }
    known.put(place, terms);
    return terms;
  }

  /// Every type of `size`.
  private static List<TermType> types(int size) {
    if (size == 0) {
      return List.of(new Bool());
    }
    var types = new ArrayList<TermType>();
    for (int part = 0; part < size; part++) {
      var ends = types(size - 1 - part);
      types(part).forEach(from -> ends.forEach(to -> types.add(new Fun(from, to))));
    }
    return types;
  }
}
