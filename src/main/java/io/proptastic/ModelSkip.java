package io.proptastic;

import java.lang.StackWalker.StackFrame;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Optional;

/**
 * Skips a property whose Lean model can't start (decision 179): says the skip's line, then throws
 * the skip of the test framework running it, an assumption that failed, with the line as its
 * message, as the {@code modelSkip} binding (E35) says. The framework is the one on the stack, and
 * its skip is loaded by name, so proptastic needs none of them; with none, a plain {@code main},
 * the line is all, and the property returns.
 */
final class ModelSkip {
  private ModelSkip() {}

  /** A test framework, the skip it reports, and the packages that are it on the stack. */
  enum Framework {
    /** TestNG, run by itself or on the JUnit Platform. */
    TESTNG("org.testng.SkipException"),
    /** JUnit 4's runners, run by themselves or by the JUnit Platform's Vintage engine. */
    JUNIT4("org.junit.AssumptionViolatedException"),
    /** The JUnit Platform: JUnit 5 and 6, Kotest and Spock. */
    PLATFORM("org.opentest4j.TestAbortedException");

    private final String skip;

    Framework(String skip) {
      this.skip = skip;
    }

    /** The skip's class's name, {@code org.testng.SkipException}. */
    String skip() {
      return skip;
    }

    /** The packages whose classes on the stack are this framework running the test. */
    private List<String> packages() {
      return switch (this) {
        case TESTNG -> List.of("org.testng.");
        case JUNIT4 -> List.of("org.junit.runners.", "org.junit.internal.runners.");
        case PLATFORM -> List.of("org.junit.platform.", "io.kotest.", "org.spockframework.");
      };
    }

    private boolean runs(String className) {
      return packages().stream().anyMatch(className::startsWith);
    }
  }

  private static final StackWalker WALKER =
      StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

  /** Says {@code line}, then throws the running framework's skip with it; with none, returns. */
  static void skip(String line) {
    skip(line, WALKER.walk(frames -> frames.map(StackFrame::getDeclaringClass).toList()));
  }

  /**
   * {@link #skip(String)} where {@code stack} is the classes on the stack, innermost first: the
   * skip is loaded by the framework's own class's loader.
   */
  static void skip(String line, List<Class<?>> stack) {
    System.out.println(line);
    var classes = stack.stream().map(Class::getName).toList();
    var thrown =
        running(classes)
            .flatMap(framework ->
                stack.stream()
                    .filter(type -> framework.runs(type.getName()))
                    .findFirst()
                    .flatMap(type -> thrown(framework, line, type.getClassLoader())));
    if (thrown.isPresent()) {
      throw thrown.get();
    }
  }

  /**
   * The framework running a test whose stack holds {@code classes}: TestNG, else JUnit 4, which the
   * Vintage engine runs on the JUnit Platform, else the JUnit Platform; none for a plain {@code
   * main}.
   */
  static Optional<Framework> running(List<String> classes) {
    return List.of(Framework.values()).stream()
        .filter(framework -> classes.stream().anyMatch(framework::runs))
        .findFirst();
  }

  /** {@code framework}'s skip saying {@code line}, as {@code loader} has it, if it has. */
  static Optional<RuntimeException> thrown(Framework framework, String line, ClassLoader loader) {
    try {
      var type = Class.forName(framework.skip(), true, loader);
      return Optional.of((RuntimeException) type.getConstructor(String.class).newInstance(line));
    } catch (ClassNotFoundException
        | NoSuchMethodException
        | InstantiationException
        | IllegalAccessException
        | InvocationTargetException
        | ClassCastException e) {
      return Optional.empty();
    }
  }
}
