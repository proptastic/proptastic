package io.proptastic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One thread's steps, in a pin of steps run on threads: {@code thread(step("withdraw", 60L))}, or
 * for record steps the records, in the order the thread takes them.
 *
 * @param steps each step: a {@link Step}, or a record step's record
 */
public record ThreadSteps(List<Object> steps) {
  /** Copies {@code steps}, so the pin can't change once it's made. */
  public ThreadSteps {
    steps = Collections.unmodifiableList(new ArrayList<>(steps));
  }
}
