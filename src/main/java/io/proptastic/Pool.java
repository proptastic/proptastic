package io.proptastic;

import io.proptastic.core.Handle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The values one run of steps kept with {@link Handles#keep}, by the handles' name, numbered in the
 * order they were kept, from 1, and which are still live: a step drops one with {@link
 * Handles#drop}. Each run has its own, so a replay keeps its own values under the same numbers.
 */
final class Pool {
  private static final ThreadLocal<@Nullable Pool> CURRENT = new ThreadLocal<>();

  private final Map<String, List<Object>> kept = new HashMap<>();
  private final Set<Handle> dropped = new HashSet<>();
  private final List<Handle> keptByTheStep = new ArrayList<>();

  /** The pool of the step running on this thread, if a step is running. */
  static Optional<Pool> current() {
    return Optional.ofNullable(CURRENT.get());
  }

  /** The step about to run on this thread keeps its values here. */
  void open() {
    keptByTheStep.clear();
    CURRENT.set(this);
  }

  /** The step has run: what it kept, in order. */
  List<Handle> close() {
    CURRENT.remove();
    return List.copyOf(keptByTheStep);
  }

  /** Keeps {@code value} as the next of {@code name}'s handles. */
  void keep(String name, Object value) {
    var values = kept.computeIfAbsent(name, unkept -> new ArrayList<>());
    values.add(value);
    keptByTheStep.add(new Handle(name, values.size()));
  }

  /** Drops each live handle of {@code name}'s that holds {@code value}, by its {@code equals}. */
  void drop(String name, Object value) {
    var values = kept.getOrDefault(name, List.of());
    for (int i = 0; i < values.size(); i++) {
      if (Objects.equals(values.get(i), value)) {
        dropped.add(new Handle(name, i + 1));
      }
    }
  }

  /** {@code name}'s live handles, in the order they were kept. */
  List<Handle> live(String name) {
    var live = new ArrayList<Handle>();
    int count = kept.getOrDefault(name, List.of()).size();
    for (int number = 1; number <= count; number++) {
      var handle = new Handle(name, number);
      if (!dropped.contains(handle)) {
        live.add(handle);
      }
    }
    return live;
  }

  /** The value {@code handle} names, while it's live. */
  Optional<Object> value(Handle handle) {
    var values = kept.getOrDefault(handle.name(), List.of());
    int at = handle.number() - 1;
    if (at < 0 || at >= values.size() || dropped.contains(handle)) {
      return Optional.empty();
    }
    return Optional.of(values.get(at));
  }

  /**
   * {@code arguments} with each handle in them its value: none if a handle isn't live, so the step
   * is skipped, as one whose precondition doesn't hold.
   */
  Optional<Object[]> resolved(List<Object> arguments) {
    var values = new Object[arguments.size()];
    for (int i = 0; i < values.length; i++) {
      var argument = arguments.get(i);
      if (argument instanceof Handle handle) {
        var value = value(handle);
        if (value.isEmpty()) {
          return Optional.empty();
        }
        values[i] = value.get();
      } else {
        values[i] = argument;
      }
    }
    return Optional.of(values);
  }
}
