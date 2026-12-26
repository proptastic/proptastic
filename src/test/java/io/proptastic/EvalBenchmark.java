package io.proptastic;

import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/// What the harness asks of a benchmark's program, whatever its property is given: an `I`, printed
/// as the paper prints it.
interface EvalBenchmark<I extends EvalDistance.Labels> {
  /// How a property's input is drawn.
  enum Way {
    /// Any input, by its type: the property's precondition rejects one that isn't valid.
    ANY("Any"),
    /// Valid inputs only: a tree's keys each within the ones above it, a term of a type drawn
    /// first.
    VALID("Valid"),
    /// Whatever a list of inserts makes of an empty tree.
    BUILT("Built");

    private final String said;

    Way(String said) {
      this.said = said;
    }

    @Override
    public String toString() {
      return said;
    }
  }

  /// A bug, a property it breaks, and the smallest failure the paper prints, if it found one.
  record Task<I>(String property, String bug, @Nullable I printed) {
    /// The task on a line of a program's file: its property, bug and answer.
    private static <I> Task<I> read(String line, Function<String, I> answer) {
      var words = line.split(" ", 3);
      return new Task<>(words[0], words[1], words[2].equals("-") ? null : answer.apply(words[2]));
    }

    /// Its property and its bug.
    String name() {
      return property + " " + bug;
    }

    /// This, with no bug planted.
    Task<I> sound() {
      return new Task<>(property, "", null);
    }
  }

  /// The tasks in `file`, one a line, each answer read by `answer`.
  static <I> List<Task<I>> read(String file, Function<String, I> answer) {
    return lines(file).stream().map(line -> Task.read(line, answer)).toList();
  }

  /// The lines of the benchmark's own `file`.
  static List<String> lines(String file) {
    try (InputStream in = EvalBenchmark.class.getResourceAsStream("evaluating/" + file)) {
      var text =
          new String(Objects.requireNonNull(in, file).readAllBytes(), StandardCharsets.UTF_8);
      return text.lines().toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  String name();

  List<Task<I>> tasks();

  /// What the task's property is given, drawn by `way`: several draws, as its own arguments would
  /// be.
  Domain<I> inputs(Way way, Task<I> task);

  /// The simplest choices that draw `input` by `way`, or null if none do.
  @Nullable TypedChoices choicesOf(Way way, I input);

  /// The property's precondition.
  boolean valid(Task<I> task, I input);

  /// Whether the property holds of `input`, which is valid.
  boolean holds(Task<I> task, I input);

  /// Whether the property fails on `input`, which must be valid to be given to it.
  default boolean fails(Task<I> task, I input) {
    return valid(task, input) && !holds(task, input);
  }

  int size(I input);

  /// Every failure of `size`.
  List<I> failures(Task<I> task, int size);

  /// Every failure of the smallest size up to `most` that has any; none if none has.
  default List<I> smallest(Task<I> task, int most) {
    return IntStream.rangeClosed(0, most)
        .mapToObj(size -> failures(task, size))
        .filter(failures -> !failures.isEmpty())
        .findFirst()
        .orElse(List.of());
  }

  /// The smallest failures of a task, as we found them before: where the paper prints none, or
  /// where a search for those tied with the printed one, which is first, takes too long.
  default List<I> ours(Task<I> task) {
    return List.of();
  }

  /// The answers `tasks` has for `task`, in order.
  static <I> List<I> answersTo(Task<I> task, List<Task<I>> tasks) {
    return tasks.stream()
        .filter(one -> one.name().equals(task.name()))
        .map(one -> Objects.requireNonNull(one.printed()))
        .toList();
  }
}
