package io.proptastic;

import io.proptastic.EvalDistance.Labelled;
import io.proptastic.EvalFsub.Term;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/// System F with subtyping, its type variables and its term variables counted apart, each from the
/// nearest binder of its kind: its terms, their types and how one reduces, from textbook
/// definitions, each bug worked out from its name and the answer the paper prints.
///
/// Finding a term's type ([EvalFsubAround]) moves and replaces type variables too, so a bug there
/// is in the types as well: some printed answers fail only then.
final class EvalFsub implements EvalBenchmark<Term> {
  /// A type, printed as the paper prints one: `(All Top (TVar 0))`.
  sealed interface TermType extends EvalDistance.Labels permits Top, TVar, Arr, All {
    int size();

    /// Whether each of its variables is bound by one of the `binders` around it, or in it.
    boolean isClosed(int binders);

    /// This with each variable bound `from` type binders out or further moved one more.
    TermType shifted(String bug, int from);

    /// This with `with` in place of the variable `at`, whose binder goes.
    TermType replaced(String bug, int at, TermType with);

    /// The type next in `words`.
    static TermType read(EvalWords words) {
      var word = words.take();
      return switch (word) {
        case "Top" -> new Top();
        case "TVar" -> new TVar(words.number());
        case "Arr" -> new Arr(read(words), read(words));
        case "All" -> new All(read(words), read(words));
        default -> throw new IllegalArgumentException("no type is " + word);
      };
    }
  }

  record Top() implements TermType {
    @Override
    public int size() {
      return 0;
    }

    @Override
    public boolean isClosed(int binders) {
      return true;
    }

    @Override
    public TermType shifted(String bug, int from) {
      return this;
    }

    @Override
    public TermType replaced(String bug, int at, TermType with) {
      return this;
    }

    @Override
    public void label(Labelled all) {
      all.leaf("Top");
    }

    @Override
    public String toString() {
      return "Top";
    }
  }

  /// A type variable, `out` type binders between it and its own: below 0 only where a bug made it
  /// so.
  record TVar(int out) implements TermType {
    @Override
    public int size() {
      return 1 + Math.abs(out);
    }

    @Override
    public boolean isClosed(int binders) {
      return out >= 0 && out < binders;
    }

    @Override
    public TermType shifted(String bug, int from) {
      boolean moves =
          switch (bug) {
            case "tshift_tvar_all" -> true;
            case "tshift_tvar_no_incr" -> false;
            default -> out >= from;
          };
      return moves ? new TVar(out + 1) : this;
    }

    @Override
    public TermType replaced(String bug, int at, TermType with) {
      if (out == at) {
        return with;
      }
      boolean moves =
          switch (bug) {
            case "tsubst_tvar_flip" -> out < at;
            case "tsubst_tvar_no_shift" -> false;
            case "tsubst_tvar_over_shift" -> true;
            default -> out > at;
          };
      return moves ? new TVar(out - 1) : this;
    }

    @Override
    public void label(Labelled all) {
      all.word("TVar", () -> all.leaf(out));
    }

    @Override
    public String toString() {
      return "(TVar " + out + ")";
    }
  }

  /// A function's type.
  record Arr(TermType from, TermType to) implements TermType {
    @Override
    public int size() {
      return 1 + from.size() + to.size();
    }

    @Override
    public boolean isClosed(int binders) {
      return from.isClosed(binders) && to.isClosed(binders);
    }

    @Override
    public TermType shifted(String bug, int start) {
      return new Arr(from.shifted(bug, start), to.shifted(bug, start));
    }

    @Override
    public TermType replaced(String bug, int at, TermType with) {
      return new Arr(from.replaced(bug, at, with), to.replaced(bug, at, with));
    }

    @Override
    public void label(Labelled all) {
      labelled(all, "Arr", from, to);
    }

    @Override
    public String toString() {
      return "(Arr " + from + " " + to + ")";
    }
  }

  /// A bound, and a type under a variable that has it.
  record All(TermType bound, TermType body) implements TermType {
    @Override
    public int size() {
      return 1 + bound.size() + body.size();
    }

    @Override
    public boolean isClosed(int binders) {
      return bound.isClosed(binders) && body.isClosed(binders + 1);
    }

    @Override
    public TermType shifted(String bug, int from) {
      int within = bug.equals("tshift_all_no_incr") ? from : from + 1;
      return new All(bound.shifted(bug, from), body.shifted(bug, within));
    }

    @Override
    public TermType replaced(String bug, int at, TermType with) {
      var moved = bug.equals("tsubst_all_no_tshift") ? with : with.shifted(bug, 0);
      return new All(bound.replaced(bug, at, with), body.replaced(bug, at + 1, moved));
    }

    @Override
    public void label(Labelled all) {
      labelled(all, "All", bound, body);
    }

    @Override
    public String toString() {
      return "(All " + bound + " " + body + ")";
    }
  }

  private static void labelled(
      Labelled all, String word, EvalDistance.Labels one, EvalDistance.Labels other) {
    all.word(
        word,
        () -> {
          one.label(all);
          other.label(all);
        });
  }

  /// A term, printed as the paper prints one: `(TApp (TAbs Top (Abs (TVar 0) (Var 0))) Top)`.
  sealed interface Term extends EvalDistance.Labels permits Var, Abs, App, TAbs, TApp {
    /// 1 for each part that has parts, and each number, as a tree's size.
    int size();

    /// This with each term variable bound `from` term binders out or further moved one more.
    Term shifted(String bug, int from);

    /// This with each type variable bound `from` type binders out or further moved one more.
    Term typesShifted(String bug, int from);

    /// This with `with` in place of the term variable `at`, whose binder goes.
    Term replaced(String bug, int at, Term with);

    /// This with `with` in place of the type variable `at`, whose binder goes.
    Term typeReplaced(String bug, int at, TermType with);

    /// One step on: the leftmost, outermost application of an abstraction, under binders too, as
    /// the printed answers need. Null where there's none.
    @Nullable Term step(String bug);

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
        case "Abs" -> new Abs(TermType.read(words), read(words));
        case "App" -> new App(read(words), read(words));
        case "TAbs" -> new TAbs(TermType.read(words), read(words));
        case "TApp" -> new TApp(read(words), TermType.read(words));
        default -> throw new IllegalArgumentException("no term is " + word);
      };
    }
  }

  /// A term variable, `out` term binders between it and its own.
  record Var(int out) implements Term {
    @Override
    public int size() {
      return 1 + Math.abs(out);
    }

    @Override
    public Term shifted(String bug, int from) {
      boolean moves =
          switch (bug) {
            case "shift_var_all" -> true;
            case "shift_var_no_incr" -> false;
            default -> out >= from;
          };
      return moves ? new Var(out + 1) : this;
    }

    @Override
    public Term typesShifted(String bug, int from) {
      return this;
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      if (out == at) {
        return with;
      }
      boolean moves =
          switch (bug) {
            case "subst_var_flip" -> out < at;
            case "subst_var_no_decr" -> false;
            default -> out > at;
          };
      return moves ? new Var(out - 1) : this;
    }

    @Override
    public Term typeReplaced(String bug, int at, TermType with) {
      return this;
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

  record Abs(TermType from, Term body) implements Term {
    @Override
    public int size() {
      return 1 + from.size() + body.size();
    }

    @Override
    public Term shifted(String bug, int start) {
      int within = bug.equals("shift_abs_no_incr") ? start : start + 1;
      return new Abs(from, body.shifted(bug, within));
    }

    @Override
    public Term typesShifted(String bug, int start) {
      return new Abs(from.shifted(bug, start), body.typesShifted(bug, start));
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      var moved = bug.equals("subst_abs_no_shift") ? with : with.shifted(bug, 0);
      int within = bug.equals("subst_abs_no_incr") ? at : at + 1;
      return new Abs(from, body.replaced(bug, within, moved));
    }

    @Override
    public Term typeReplaced(String bug, int at, TermType with) {
      return new Abs(from.replaced(bug, at, with), body.typeReplaced(bug, at, with));
    }

    @Override
    public @Nullable Term step(String bug) {
      var next = body.step(bug);
      return next == null ? null : new Abs(from, next);
    }

    @Override
    public void label(Labelled all) {
      labelled(all, "Abs", from, body);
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
    public Term shifted(String bug, int from) {
      return new App(function.shifted(bug, from), argument.shifted(bug, from));
    }

    @Override
    public Term typesShifted(String bug, int from) {
      return new App(function.typesShifted(bug, from), argument.typesShifted(bug, from));
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      return new App(function.replaced(bug, at, with), argument.replaced(bug, at, with));
    }

    @Override
    public Term typeReplaced(String bug, int at, TermType with) {
      return new App(function.typeReplaced(bug, at, with), argument.typeReplaced(bug, at, with));
    }

    @Override
    public @Nullable Term step(String bug) {
      if (function instanceof Abs made) {
        return made.body.replaced(bug, 0, argument);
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
      labelled(all, "App", function, argument);
    }

    @Override
    public String toString() {
      return "(App " + function + " " + argument + ")";
    }
  }

  /// An abstraction over a type that has a bound.
  record TAbs(TermType bound, Term body) implements Term {
    @Override
    public int size() {
      return 1 + bound.size() + body.size();
    }

    @Override
    public Term shifted(String bug, int from) {
      return new TAbs(bound, body.shifted(bug, from));
    }

    @Override
    public Term typesShifted(String bug, int from) {
      int within = bug.equals("shift_typ_tabs_no_incr") ? from : from + 1;
      return new TAbs(bound.shifted(bug, from), body.typesShifted(bug, within));
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      var moved = bug.equals("subst_tabs_no_shift") ? with : with.typesShifted(bug, 0);
      return new TAbs(bound, body.replaced(bug, at, moved));
    }

    @Override
    public Term typeReplaced(String bug, int at, TermType with) {
      var moved = bug.equals("subst_typ_tabs_no_shift") ? with : with.shifted(bug, 0);
      int within = bug.equals("subst_typ_tabs_no_incr") ? at : at + 1;
      return new TAbs(bound.replaced(bug, at, with), body.typeReplaced(bug, within, moved));
    }

    @Override
    public @Nullable Term step(String bug) {
      var next = body.step(bug);
      return next == null ? null : new TAbs(bound, next);
    }

    @Override
    public void label(Labelled all) {
      labelled(all, "TAbs", bound, body);
    }

    @Override
    public String toString() {
      return "(TAbs " + bound + " " + body + ")";
    }
  }

  /// A term applied to a type.
  record TApp(Term function, TermType argument) implements Term {
    @Override
    public int size() {
      return 1 + function.size() + argument.size();
    }

    @Override
    public Term shifted(String bug, int from) {
      return new TApp(function.shifted(bug, from), argument);
    }

    @Override
    public Term typesShifted(String bug, int from) {
      return new TApp(function.typesShifted(bug, from), argument.shifted(bug, from));
    }

    @Override
    public Term replaced(String bug, int at, Term with) {
      return new TApp(function.replaced(bug, at, with), argument);
    }

    @Override
    public Term typeReplaced(String bug, int at, TermType with) {
      return new TApp(function.typeReplaced(bug, at, with), argument.replaced(bug, at, with));
    }

    @Override
    public @Nullable Term step(String bug) {
      if (function instanceof TAbs made) {
        return made.body.typeReplaced(bug, 0, argument);
      }
      var next = function.step(bug);
      return next == null ? null : new TApp(next, argument);
    }

    @Override
    public void label(Labelled all) {
      labelled(all, "TApp", function, argument);
    }

    @Override
    public String toString() {
      return "(TApp " + function + " " + argument + ")";
    }
  }

  private final List<Task<Term>> tasks = EvalBenchmark.read("fsub.txt", Term::read);

  /// The answers tied with each printed one, which is first.
  private final List<Task<Term>> ties = EvalBenchmark.read("fsub-ties.txt", Term::read);

  private final Known known = new Known();

  @Override
  public String name() {
    return "fsub";
  }

  @Override
  public List<Task<Term>> tasks() {
    return tasks;
  }

  @Override
  public Domain<Term> inputs(Way way, Task<Term> task) {
    return EvalFsubDrawn.terms(way);
  }

  @Override
  public @Nullable TypedChoices choicesOf(Way way, Term term) {
    return EvalFsubSpelled.choicesOf(way, term);
  }

  /// Whether the program, its bug planted, finds a type for `term`.
  @Override
  public boolean valid(Task<Term> task, Term term) {
    return EvalFsubAround.nothing(task.bug()).typeOf(term) != null;
  }

  /// Reducing a term leaves it a type below its own: by one step, or by as many as there are.
  @Override
  public boolean holds(Task<Term> task, Term term) {
    var reduced = term;
    for (int step = EvalStlc.steps(task); step > 0 && reduced.size() <= EvalStlc.LARGEST; step--) {
      var next = reduced.step(task.bug());
      if (next == null) {
        break;
      }
      reduced = next;
    }
    var around = EvalFsubAround.nothing(task.bug());
    var after = around.typeOf(reduced);
    var before = around.typeOf(term);
    return after != null && before != null && around.isBelow(after, before);
  }

  @Override
  public int size(Term term) {
    return term.size();
  }

  @Override
  public List<Term> failures(Task<Term> task, int size) {
    return known.terms(0, 0, size).stream().filter(term -> fails(task, term)).toList();
  }

  @Override
  public List<Term> ours(Task<Term> task) {
    return EvalBenchmark.answersTo(task, ties);
  }

  /// Every type and term of each size under each number of binders, kept, as larger ones hold them.
  static final class Known {
    /// Under how many type binders and term binders.
    private record Place(int types, int vars, int size) {}

    private final Map<Place, List<TermType>> types = new HashMap<>();
    private final Map<Place, List<Term>> terms = new HashMap<>();

    List<TermType> types(int binders, int size) {
      var place = new Place(binders, 0, size);
      var kept = types.get(place);
      if (kept != null) {
        return kept;
      }
      var all = new ArrayList<TermType>();
      if (size == 0) {
        all.add(new Top());
      } else if (size <= binders) {
        all.add(new TVar(size - 1));
      }
      for (int part = 0; part < size; part++) {
        var ones = types(binders, part);
        var ends = types(binders, size - 1 - part);
        ones.forEach(from -> ends.forEach(to -> all.add(new Arr(from, to))));
        var bodies = types(binders + 1, size - 1 - part);
        ones.forEach(bound -> bodies.forEach(body -> all.add(new All(bound, body))));
      }
      types.put(place, all);
      return all;
    }

    /// All but the ones that apply a term abstraction to a type or a type abstraction to a term,
    /// which never have a type.
    List<Term> terms(int typeBinders, int binders, int size) {
      var place = new Place(typeBinders, binders, size);
      var kept = terms.get(place);
      if (kept != null) {
        return kept;
      }
      var all = new ArrayList<Term>();
      if (size > 0 && size <= binders) {
        all.add(new Var(size - 1));
      }
      for (int part = 0; part < size; part++) {
        int rest = size - 1 - part;
        abstracted(place, part, all);
        var functions = terms(typeBinders, binders, rest);
        applied(functions, types(typeBinders, part), all);
        var arguments = terms(typeBinders, binders, part);
        functions.stream()
            .filter(function -> !(function instanceof TAbs))
            .forEach(
                function -> arguments.forEach(argument -> all.add(new App(function, argument))));
      }
      all.trimToSize();
      terms.put(place, all);
      return all;
    }

    /// Adds the abstractions at `place` over a type of size `part`.
    private void abstracted(Place place, int part, List<Term> all) {
      int rest = place.size - 1 - part;
      var bodies = terms(place.types, place.vars + 1, rest);
      var typeBodies = terms(place.types + 1, place.vars, rest);
      for (var type : types(place.types, part)) {
        bodies.forEach(body -> all.add(new Abs(type, body)));
        typeBodies.forEach(body -> all.add(new TAbs(type, body)));
      }
    }

    private static void applied(List<Term> functions, List<TermType> arguments, List<Term> all) {
      functions.stream()
          .filter(function -> !(function instanceof Abs))
          .forEach(
              function -> arguments.forEach(argument -> all.add(new TApp(function, argument))));
    }
  }
}
