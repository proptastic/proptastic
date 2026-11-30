package io.proptastic.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A failure's stack as its test reads, for a build tool's summary of it: the check's body, a
 * lambda, is the test method at the body's line, and proptastic's frames between the two go.
 * Maven's Surefire builds a failure's summary line from the frames in the test's class, so the
 * lambda's frame read as {@code SortTest.sortKeepsSize:18->lambda$sortKeepsSize$e36ab020$1:18}; it
 * reads as {@code SortTest.sortKeepsSize:18}, the assertion's line, whether the body spans one line
 * or several.
 *
 * <p>A lambda is javac's {@code lambda$sortKeepsSize$0} (or {@code lambda$sortKeepsSize$e36ab020$1}
 * for a serializable one, as a check is), Kotlin's {@code sortKeepsSize$lambda$0}, or a Groovy
 * closure's {@code doCall} in a class of its own named for its method, {@code
 * SortSpec$__spock_feature_0_0_closure1} for Spock's {@code $spock_feature_0_0}. A stack with no
 * such frame, or no frame of the method it's in below it, is left as it was.
 */
final class TestFrames {
  private TestFrames() {}

  static StackTraceElement[] asTheTest(StackTraceElement[] frames) {
    for (int at = 0; at < frames.length; at++) {
      var itsTest = testOf(frames[at]);
      if (itsTest.isEmpty()) {
        continue;
      }
      for (int below = at + 1; below < frames.length; below++) {
        if (itsTest.get().test(frames[below])) {
          return joined(frames, at, below);
        }
      }
      return frames;
    }
    return frames;
  }

  /** When {@code body} is a lambda's or a closure's, what its test method's frame is. */
  private static Optional<Predicate<StackTraceElement>> testOf(StackTraceElement body) {
    var method = enclosing(body.getMethodName());
    if (method.isPresent()) {
      return Optional.of(
          frame ->
              frame.getClassName().equals(body.getClassName())
                  && frame.getMethodName().equals(method.get()));
    }
    return closure(body).map(closure -> closure::isWrittenIn);
  }

  /**
   * A Groovy closure's class: the class it's written in, and its method, {@code $} as {@code _}.
   */
  private record Closure(String owner, String method) {
    boolean isWrittenIn(StackTraceElement frame) {
      return frame.getClassName().equals(owner)
          && frame.getMethodName().replace('$', '_').equals(method);
    }
  }

  /** The closure {@code frame} is the body of, when it's one: {@code doCall} in its own class. */
  private static Optional<Closure> closure(StackTraceElement frame) {
    if (!frame.getMethodName().equals("doCall")) {
      return Optional.empty();
    }
    var type = frame.getClassName();
    int nested = type.indexOf("$_");
    int end = type.lastIndexOf("_closure");
    if (nested < 0 || end <= nested + 2) {
      return Optional.empty();
    }
    return Optional.of(new Closure(type.substring(0, nested), type.substring(nested + 2, end)));
  }

  /**
   * The frames above {@code body}, the body as the test method at {@code below} at the body's line,
   * and those below the test's frame.
   */
  private static StackTraceElement[] joined(StackTraceElement[] frames, int body, int below) {
    var out = new ArrayList<>(Arrays.asList(frames).subList(0, body));
    var lambda = frames[body];
    var test = frames[below];
    out.add(
        new StackTraceElement(
            test.getClassLoaderName(),
            test.getModuleName(),
            test.getModuleVersion(),
            test.getClassName(),
            test.getMethodName(),
            lambda.getFileName(),
            lambda.getLineNumber()));
    out.addAll(Arrays.asList(frames).subList(below + 1, frames.length));
    return out.toArray(StackTraceElement[]::new);
  }

  /**
   * The method a lambda is written in, by the name its compiler gives it: {@code sortKeepsSize} for
   * javac's {@code lambda$sortKeepsSize$0} or Kotlin's {@code sortKeepsSize$lambda$0}.
   */
  static Optional<String> enclosing(String lambda) {
    if (lambda.startsWith("lambda$")) {
      int end = lambda.indexOf('$', "lambda$".length());
      return end > "lambda$".length()
          ? Optional.of(lambda.substring("lambda$".length(), end))
          : Optional.empty();
    }
    int kotlin = lambda.indexOf("$lambda$");
    return kotlin > 0 ? Optional.of(lambda.substring(0, kotlin)) : Optional.empty();
  }
}
