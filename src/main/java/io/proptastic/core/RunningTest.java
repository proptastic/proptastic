package io.proptastic.core;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The class a test runs in, as its framework says it (decision 214). The stack gives the class a
 * test is written in, and for a test two classes inherit that's one class for both.
 *
 * <p>JUnit's Platform tells {@link RunningTestListener} as each test starts, and TestNG is asked.
 */
final class RunningTest {
  /**
   * The class JUnit's Platform said this thread's test runs in, by name. A thread JUnit starts for
   * a test's timeout takes it from the test's own.
   */
  private static final ThreadLocal<@Nullable String> NOW = new InheritableThreadLocal<>();

  private RunningTest() {}

  /** A test of the class called {@code name} starts on this thread. */
  static void started(String name) {
    NOW.set(name);
  }

  /** This thread's test ended. */
  static void finished() {
    NOW.remove();
  }

  /**
   * The class whose test, written in {@code written} and marked with {@code marks}, runs now:
   * {@code written} or one that inherits it. {@code written} where no framework says, or says a
   * class that doesn't inherit it, so a word left by another test names nothing.
   */
  static Class<?> of(Class<?> written, Annotation[] marks) {
    return testNg(marks)
        .or(() -> Optional.ofNullable(NOW.get()).flatMap(name -> named(name, written)))
        .filter(written::isAssignableFrom)
        .orElse(written);
  }

  private static Optional<Class<?>> named(String name, Class<?> written) {
    if (name.equals(written.getName())) {
      return Optional.of(written);
    }
    try {
      return Optional.of(Class.forName(name, false, written.getClassLoader()));
    } catch (ClassNotFoundException | LinkageError e) {
      return Optional.empty();
    }
  }

  /** What TestNG's {@code Reporter} says, where one of {@code marks} is TestNG's. */
  private static Optional<Class<?>> testNg(Annotation[] marks) {
    return Arrays.stream(marks)
        .map(Annotation::annotationType)
        .filter(mark -> mark.getName().equals("org.testng.annotations.Test"))
        .findFirst()
        .flatMap(RunningTest::reported);
  }

  /** {@code Reporter.getCurrentTestResult().getTestClass().getRealClass()}, where there is one. */
  private static Optional<Class<?>> reported(Class<?> mark) {
    try {
      var loader = mark.getClassLoader();
      var result =
          Class.forName("org.testng.Reporter", true, loader)
              .getMethod("getCurrentTestResult")
              .invoke(null);
      if (result == null) {
        return Optional.empty();
      }
      var in = Class.forName("org.testng.ITestResult", false, loader).getMethod("getTestClass");
      var real = Class.forName("org.testng.IClass", false, loader).getMethod("getRealClass");
      return real.invoke(in.invoke(result)) instanceof Class<?> type
          ? Optional.of(type)
          : Optional.empty();
    } catch (ReflectiveOperationException | LinkageError e) {
      return Optional.empty();
    }
  }
}
