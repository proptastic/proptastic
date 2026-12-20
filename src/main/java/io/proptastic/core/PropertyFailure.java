package io.proptastic.core;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.opentest4j.AssertionFailedError;

/**
 * A property's counterexample, thrown in place of the check's own failure and built from it. The
 * line of the test the assertion is on comes first, where its source can be found ({@link
 * SourceLine}), then the assertion's message, untouched but for the blank lines at its ends, then a
 * blank line and proptastic's report:
 *
 * <pre>
 * ↳ assertEquals(xs.size(), new TreeSet&lt;&gt;(xs).size())   SortTest.java:20
 * expected: &lt;2&gt; but was: &lt;1&gt;
 *
 * sortBySetKeepsSize failed after 2 tries (seed 0x1ba2e4772f7cf8cc)
 *   shrunk counterexample: xs = [0, 0]
 *                  pin it: .example(List.of(0, 0))
 * </pre>
 *
 * It keeps what an IDE and a build tool read from the original: {@code expected} and {@code actual}
 * (from opentest4j, or from a JUnit 4 or Truth {@code ComparisonFailure}), and its stack trace, so
 * the top frame is the assertion's line, with the check's body read as the test method there
 * ({@link TestFrames}). The original is the cause. Something that isn't an assertion, an NPE say,
 * leads with its type: {@code NullPointerException: …}.
 */
public final class PropertyFailure extends AssertionFailedError {
  private static final long serialVersionUID = 1L;

  private final Counterexample counterexample;
  private final String report;

  /** The counterexample on one line, and the line that pins it, if it has a source form. */
  public record Counterexample(String input, @Nullable String pin) implements Serializable {
    private static final long serialVersionUID = 1L;
  }

  private PropertyFailure(
      String message, Throwable cause, Counterexample counterexample, String report) {
    super(message, cause);
    this.counterexample = counterexample;
    this.report = report;
  }

  private PropertyFailure(
      String message,
      Object expected,
      Object actual,
      Throwable cause,
      Counterexample counterexample,
      String report) {
    super(message, expected, actual, cause);
    this.counterexample = counterexample;
    this.report = report;
  }

  /**
   * The failure for {@code original} with proptastic's {@code report}; {@code verdict} heads it
   * when an agent reads it.
   */
  public static PropertyFailure of(
      Throwable failed, String report, String verdict, Counterexample counterexample) {
    // a step's own failure leads, with the line naming the step under it
    var original = failed instanceof StepFailed step ? step.failure() : failed;
    var lead = lead(original);
    if (failed instanceof StepFailed step) {
      lead = lead == null ? step.line() : lead + "\n" + step.line();
    }
    var line = SourceLine.of(original, Caller.find().type(), Report.width());
    if (line.isPresent()) {
      lead = lead == null ? line.get() : line.get() + "\n" + lead;
    }
    var message = lead == null ? report : lead + "\n\n" + report;
    if (Agent.on()) {
      message = Agent.wrap(verdict, message);
    } else {
      message = Colour.painted(message);
    }
    var compared = compared(original);
    var failure =
        compared.isPresent()
            ? new PropertyFailure(
                message, compared.get()[0], compared.get()[1], original, counterexample, report)
            : new PropertyFailure(message, original, counterexample, report);
    failure.setStackTrace(TestFrames.asTheTest(original.getStackTrace()));
    return failure;
  }

  /**
   * What leads the message: an assertion's own message, or anything else's type and message, {@code
   * NullPointerException: …}; none for an assertion that says nothing.
   */
  private static @Nullable String lead(Throwable original) {
    var said = original.getMessage();
    if (original instanceof AssertionError) {
      return said == null || said.isBlank() ? null : withoutLeadingBlankLines(said).stripTrailing();
    }
    return original.getClass().getSimpleName() + (said == null ? "" : ": " + said.stripTrailing());
  }

  /**
   * {@code message} from its first line with something on it: AssertJ's begins with a line break.
   * That line keeps its indent, and the lines after it their layout.
   */
  private static String withoutLeadingBlankLines(String message) {
    int start = 0;
    int end = message.indexOf('\n');
    while (end >= 0 && message.substring(start, end).isBlank()) {
      start = end + 1;
      end = message.indexOf('\n', start);
    }
    return message.substring(start);
  }

  /** The original's expected and actual values, if it has them. */
  private static Optional<Object[]> compared(Throwable original) {
    if (original instanceof AssertionFailedError failed) {
      if (failed.isExpectedDefined() && failed.isActualDefined()) {
        return Optional.of(
            new Object[] {
              failed.getExpected().getEphemeralValue(), failed.getActual().getEphemeralValue()
            });
      }
      return Optional.empty();
    }
    // JUnit 4's and Truth's ComparisonFailure, by their methods: neither is ours to depend on
    for (Class<?> type = original.getClass(); type != null; type = type.getSuperclass()) {
      if (type.getSimpleName().endsWith("ComparisonFailure")) {
        try {
          Method expected = original.getClass().getMethod("getExpected");
          Method actual = original.getClass().getMethod("getActual");
          expected.setAccessible(true);
          actual.setAccessible(true);
          return Optional.of(new Object[] {expected.invoke(original), actual.invoke(original)});
        } catch (ReflectiveOperationException | RuntimeException e) {
          return Optional.empty();
        }
      }
    }
    return Optional.empty();
  }

  /** The counterexample on one line, {@code xs = [0, 0]}. */
  public String input() {
    return counterexample.input();
  }

  /** The line that pins it, {@code .example(List.of(0, 0))}, if there is one. */
  public Optional<String> pin() {
    return Optional.ofNullable(counterexample.pin());
  }

  /** proptastic's block alone, without the assertion's message. */
  public String report() {
    return report;
  }
}
