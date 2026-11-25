package io.proptastic.core;

import java.lang.StackWalker.StackFrame;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The test a property runs in, found on the stack when {@code .check} is called: the nearest
 * method marked as a test ({@code @Test}, {@code @ParameterizedTest} and the like, by their simple
 * names, so no test framework is needed here), else the nearest method outside proptastic.
 *
 * @param type the test's class, for the name of a saved failure
 * @param name the method's name, {@code sortKeepsSize}, for the failure's first line
 * @param signature the method's name and parameter types, {@code sortKeepsSize()}: the key of the
 *     property's random stream. It never includes the class, as a runner such as mutastic runs
 *     renamed copies of test classes, and the same seed must draw the same inputs there.
 */
public record Caller(Class<?> type, String name, String signature) {
  private static final Set<String> TESTS =
      Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate", "Property");

  private static final StackWalker WALKER =
      StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

  /** The id a saved failure goes under: class and signature. */
  public String id() {
    return type.getName() + "#" + signature;
  }

  public static Caller find() {
    var library = Caller.class.getProtectionDomain().getCodeSource();
    var frames =
        WALKER.walk(
            stream ->
                stream
                    .filter(frame -> !ours(frame, library))
                    .limit(64)
                    .toList());
    if (frames.isEmpty()) {
      return new Caller(Object.class, "property", "property()");
    }
    var test = frames.stream().filter(Caller::isTest).findFirst().orElse(frames.get(0));
    return of(test);
  }

  private static boolean ours(StackFrame frame, Object library) {
    var source = frame.getDeclaringClass().getProtectionDomain().getCodeSource();
    return library != null && Objects.equals(source, library)
        || library == null && frame.getClassName().startsWith("io.proptastic.");
  }

  private static boolean isTest(StackFrame frame) {
    return method(frame)
        .map(
            method ->
                Arrays.stream(method.getAnnotations())
                    .anyMatch(a -> TESTS.contains(a.annotationType().getSimpleName())))
        .orElse(false);
  }

  private static Optional<Method> method(StackFrame frame) {
    try {
      return Optional.of(
          frame
              .getDeclaringClass()
              .getDeclaredMethod(frame.getMethodName(), frame.getMethodType().parameterArray()));
    } catch (NoSuchMethodException | SecurityException e) {
      return Optional.empty();
    }
  }

  private static Caller of(StackFrame frame) {
    var signature =
        frame.getMethodName()
            + Arrays.stream(frame.getMethodType().parameterArray())
                .map(Class::getName)
                .collect(Collectors.joining(",", "(", ")"));
    return new Caller(frame.getDeclaringClass(), frame.getMethodName(), signature);
  }
}
