package io.proptastic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The steps taken on one thread before the threads start, in a pin of steps run on threads: {@code
 * first(step("open"), step("deposit", handle("account", 1), 100L))}, or for record steps the
 * records, in order.
 *
 * @param steps each step: a {@link Step}, or a record step's record
 */
public record FirstSteps(List<Object> steps) {
  /** Copies {@code steps}, so the pin can't change once it's made. */
  public FirstSteps {
    steps = Collections.unmodifiableList(new ArrayList<>(steps));
  }
}
