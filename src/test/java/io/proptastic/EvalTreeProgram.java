package io.proptastic;

import io.proptastic.EvalInput.Shape;
import io.proptastic.EvalTree.Entry;
import io.proptastic.core.TypedChoices;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/// A program that keeps entries in a tree: its operations with a bug planted, its trees drawn, and
/// the properties its tasks break, from "How to Specify It!".
abstract class EvalTreeProgram implements EvalBenchmark<EvalInput> {
  /// Thrown where a bug leaves a tree an operation has no case for, which fails.
  static final class NoCase extends RuntimeException {
    private static final long serialVersionUID = 1L;

    NoCase() {
      super("no case for this tree", null, false, false);
    }
  }

  private final String name;
  private final EvalTreeSearch search;
  private final EvalTreesDrawn drawn = new EvalTreesDrawn(this);

  /// The paper's tasks.
  private final List<Task<EvalInput>> tasks;

  EvalTreeProgram(String name, EvalTreeSearch search) {
    this.name = name;
    this.search = search;
    this.tasks = EvalBenchmark.read(name + ".txt", EvalInput::read);
  }

  abstract EvalTree insert(String bug, Entry entry, EvalTree tree);

  abstract EvalTree delete(String bug, int key, EvalTree tree);

  /// Both trees' entries, the first's value where both have a key.
  EvalTree union(String bug, EvalTree one, EvalTree other) {
    throw new IllegalArgumentException("no task of " + name + " joins two trees");
  }

  abstract boolean valid(EvalTree tree);

  /// Whether its trees are red-black ones, their nodes coloured.
  boolean isColoured() {
    return search.coloured();
  }

  @Override
  public String name() {
    return name;
  }

  @Override
  public List<Task<EvalInput>> tasks() {
    return tasks;
  }

  @Override
  public Domain<EvalInput> inputs(Way way, Task<EvalInput> task) {
    return drawn.inputs(way, shape(task));
  }

  @Override
  public @Nullable TypedChoices choicesOf(Way way, EvalInput input) {
    return drawn.choicesOf(way, input);
  }

  @Override
  public boolean valid(Task<EvalInput> task, EvalInput input) {
    return input.trees().stream().allMatch(this::valid);
  }

  @Override
  public boolean holds(Task<EvalInput> task, EvalInput input) {
    try {
      return new Judge(task.bug(), input).holds(task.property());
    } catch (NoCase stuck) {
      return false;
    }
  }

  @Override
  public int size(EvalInput input) {
    return EvalTreeSearch.size(input);
  }

  @Override
  public List<EvalInput> failures(Task<EvalInput> task, int size) {
    var failures = new ArrayList<EvalInput>();
    search.each(
        shape(task),
        size,
        input -> {
          if (!holds(task, input)) {
            failures.add(input.copy());
          }
        });
    return failures;
  }

  /// How many trees and numbers `task`'s property is given.
  private static Shape shape(Task<EvalInput> task) {
    return switch (task.property()) {
      case "UnionUnionIdem" -> new Shape(1, 0);
      case "UnionValid", "UnionModel" -> new Shape(2, 0);
      case "UnionUnionAssoc" -> new Shape(3, 0);
      case "DeleteValid", "DeleteModel" -> new Shape(1, 1);
      case "UnionPost", "DeleteUnion" -> new Shape(2, 1);
      case "InsertUnion", "UnionDeleteInsert" -> new Shape(2, 2);
      case "InsertValid", "InsertModel", "DeletePost", "DeleteDelete" -> new Shape(1, 2);
      case "InsertInsert" -> new Shape(1, 4);
      default -> new Shape(1, 3);
    };
  }

  /// The properties on one input: `one` and `other` its first trees, and `key`, `next`, `third` and
  /// `fourth` its numbers.
  private final class Judge {
    private final String bug;
    private final EvalInput input;
    private final EvalTree one;

    Judge(String bug, EvalInput input) {
      this.bug = bug;
      this.input = input;
      this.one = input.trees().get(0);
    }

    private int number(int at) {
      return input.ints().get(at);
    }

    private EvalTree other() {
      return input.trees().get(1);
    }

    private EvalTree insert(int key, int value, EvalTree tree) {
      return EvalTreeProgram.this.insert(bug, new Entry(key, value), tree);
    }

    private EvalTree delete(int key, EvalTree tree) {
      return EvalTreeProgram.this.delete(bug, key, tree);
    }

    private EvalTree union(EvalTree first, EvalTree second) {
      return EvalTreeProgram.this.union(bug, first, second);
    }

    boolean holds(String property) {
      return switch (property) {
        case "InsertValid" -> valid(insert(number(0), number(1), one));
        case "DeleteValid" -> valid(delete(number(0), one));
        case "UnionValid" -> valid(union(one, other()));
        case "InsertPost" -> insertPost(number(0), number(1), number(2));
        case "DeletePost" -> deletePost(number(0), number(1));
        case "UnionPost" -> unionPost(number(0));
        case "InsertModel" -> insertModel(number(0), number(1));
        case "DeleteModel" -> delete(number(0), one).entries().equals(without(number(0)));
        case "UnionModel" -> unionModel();
        case "InsertInsert" -> insertInsert(number(0), number(1), number(2), number(3));
        case "InsertDelete" -> insertDelete(number(0), number(1), number(2));
        case "InsertUnion" -> insertUnion(number(0), number(1));
        case "DeleteInsert" -> deleteInsert(number(0), number(1), number(2));
        case "DeleteDelete" -> deleteDelete(number(0), number(1));
        case "DeleteUnion" -> deleteUnion(number(0));
        case "UnionDeleteInsert" -> unionDeleteInsert(number(0), number(1));
        case "UnionUnionIdem" -> alike(union(one, one), one);
        case "UnionUnionAssoc" -> associates(input.trees().get(2));
        default -> throw new IllegalArgumentException(property + " isn't given " + input);
      };
    }

    private static boolean alike(EvalTree first, EvalTree second) {
      return first.entries().equals(second.entries());
    }

    private boolean insertPost(int key, int next, int value) {
      var kept = key == next ? Integer.valueOf(value) : one.get(next);
      return Objects.equals(insert(key, value, one).get(next), kept);
    }

    private boolean deletePost(int key, int next) {
      return Objects.equals(delete(key, one).get(next), key == next ? null : one.get(next));
    }

    private boolean unionPost(int key) {
      var first = one.get(key);
      return Objects.equals(union(one, other()).get(key), first == null ? other().get(key) : first);
    }

    /// The first tree's entries but `key`'s.
    private List<Entry> without(int key) {
      return one.entries().stream().filter(entry -> entry.key() != key).sorted().toList();
    }

    private boolean insertModel(int key, int value) {
      var entries = new ArrayList<>(without(key));
      entries.add(new Entry(key, value));
      entries.sort(null);
      return insert(key, value, one).entries().equals(entries);
    }

    /// Whether a union has both trees' entries in order, the first's where both have a key.
    private boolean unionModel() {
      var entries = new ArrayList<>(one.entries());
      other().entries().stream()
          .filter(entry -> one.get(entry.key()) == null)
          .forEach(entries::add);
      entries.sort(null);
      return union(one, other()).entries().equals(entries);
    }

    private boolean insertInsert(int key, int next, int value, int nextValue) {
      var once = insert(key, value, one);
      var expected = key == next ? once : insert(next, nextValue, once);
      return alike(insert(key, value, insert(next, nextValue, one)), expected);
    }

    private boolean insertDelete(int key, int next, int value) {
      var once = insert(key, value, one);
      var expected = key == next ? once : delete(next, once);
      return alike(insert(key, value, delete(next, one)), expected);
    }

    private boolean insertUnion(int key, int value) {
      return alike(
          insert(key, value, union(one, other())), union(insert(key, value, one), other()));
    }

    private boolean deleteInsert(int key, int next, int value) {
      var once = delete(key, one);
      var expected = key == next ? once : insert(next, value, once);
      return alike(delete(key, insert(next, value, one)), expected);
    }

    private boolean deleteDelete(int key, int next) {
      return alike(delete(key, delete(next, one)), delete(next, delete(key, one)));
    }

    private boolean deleteUnion(int key) {
      return alike(delete(key, union(one, other())), union(delete(key, one), delete(key, other())));
    }

    private boolean unionDeleteInsert(int key, int value) {
      return alike(
          union(delete(key, one), insert(key, value, other())),
          insert(key, value, union(one, other())));
    }

    /// The one property that asks for the same shape too.
    private boolean associates(EvalTree third) {
      return union(union(one, other()), third).equals(union(one, union(other(), third)));
    }
  }
}
