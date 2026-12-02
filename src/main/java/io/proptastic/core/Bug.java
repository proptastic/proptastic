package io.proptastic.core;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Which bug a failure is, so shrinking keeps the one it was given: a smaller input that fails some
 * other way is another bug, and its counterexample would explain a failure nobody saw. Two failures
 * are the same bug when they are of the same type, and either fail at the same place or say a
 * message of the same shape.
 *
 * @param type the failure's class, {@code org.opentest4j.AssertionFailedError}
 * @param location where it was thrown and the first line of the test's class it passed through: an
 *     assertion's line in the check, or the call into the code that threw
 * @param shape the message with the values in it taken out, {@code expected: <#> but was: <#>}
 */
public record Bug(String type, String location, String shape) {
  private static final Pattern QUOTED = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");
  private static final Pattern ANGLED = Pattern.compile("<[^<>]*(?:<[^<>]*>[^<>]*)*>");
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");

  /**
   * The bug {@code failure} is, its place found in {@code test}, the test's class. A broken
   * invariant is keyed on its name, as every invariant breaks from the same place with a message of
   * the same shape; a failed step is its own failure's bug.
   */
  public static Bug of(Throwable failure, Class<?> test) {
    if (failure instanceof InvariantBroken broken) {
      var key = "invariant " + broken.invariant();
      return new Bug(failure.getClass().getName(), key, key);
    }
    if (failure instanceof NotAllowed notAllowed) {
      var key = "spec " + notAllowed.spec();
      return new Bug(failure.getClass().getName(), key, key);
    }
    if (failure instanceof StepFailed step) {
      return of(step.failure(), test);
    }
    if (failure instanceof Interleaved interleaved) {
      var bug = interleaved.bug();
      if (bug == null) {
        return of(java.util.Objects.requireNonNull(interleaved.getCause()), test);
      }
      var key = "threads " + bug;
      return new Bug(failure.getClass().getName(), key, key);
    }
    return new Bug(
        failure.getClass().getName(), location(failure, test), shape(failure.getMessage()));
  }

  /** Whether {@code other} is this bug: the same type, and the same place or message shape. */
  public boolean same(Bug other) {
    return type.equals(other.type)
        && (location.equals(other.location) || shape.equals(other.shape));
  }

  /** {@code message} without the values in it: strings, angled values and numbers. */
  public static String shape(@Nullable String message) {
    if (message == null) {
      return "";
    }
    var shaped = QUOTED.matcher(message).replaceAll("\"…\"");
    shaped = ANGLED.matcher(shaped).replaceAll("<#>");
    return NUMBER.matcher(shaped).replaceAll("#");
  }

  private static String location(Throwable failure, Class<?> test) {
    var frames = failure.getStackTrace();
    if (frames.length == 0) {
      return "";
    }
    var thrown = frames[0].getClassName() + ":" + frames[0].getLineNumber();
    for (var frame : frames) {
      if (frame.getClassName().startsWith(test.getName())) {
        return thrown + " " + frame.getClassName() + ":" + frame.getLineNumber();
      }
    }
    return thrown;
  }
}
