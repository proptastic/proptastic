package io.proptastic.core;

import io.proptastic.Internal;
import java.lang.StackWalker.StackFrame;
import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The test a property runs in, found on the stack when {@code .check} is called: the nearest method
 * marked as a test ({@code @Test}, {@code @ParameterizedTest} and the like, by their simple names,
 * so no test framework is needed here), Spock's feature method by its {@code @FeatureMetadata}
 * name, a Kotlin test lambda (Kotest's) by its spec's file and line, else the nearest method
 * outside proptastic and the Groovy runtime, by its line.
 *
 * @param type the class the test is written in, which its source and its stack frames name
 * @param running the class the test runs in, for its id and the name of a saved counterexample:
 *     {@code type}, or the one that inherits the test from it ({@link RunningTest})
 * @param name the test's name, {@code sortKeepsSize}, for the failure's first line
 * @param signature the method's name and parameter types, {@code sortKeepsSize()}: the key of the
 *     property's random stream, and with the class the id a counterexample is saved under. It never
 *     includes the class, as a runner such as mutastic runs renamed copies of test classes, and the
 *     same seed must draw the same inputs there.
 * @param selector what a rerun line names in the class to run this test alone; none runs the class
 * @param display the name the test's framework shows for it, given in the code: JUnit's
 *     {@code @DisplayName}, TestNG's {@code @Test(description = …)}; none when the code gives none
 */
@Internal
public record Caller(
    Class<?> type,
    Class<?> running,
    String name,
    String signature,
    Optional<String> selector,
    Optional<String> display) {
  private static final Set<String> TESTS =
      Set.of(
          "Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate", "Property");

  /** JUnit's mark for the name a test is shown by, its {@code value}. */
  private static final String DISPLAY_NAME = "DisplayName";

  /** What a TestNG test is shown by: its {@code @Test}'s {@code description}. */
  private static final String DESCRIPTION = "description";

  /** Spock's mark on a feature method, whose {@code name} is the feature's. */
  private static final String FEATURE = "FeatureMetadata";

  /** What the Groovy runtime calls through: never a test. */
  private static final List<String> RUNTIME =
      List.of("org.codehaus.groovy.", "groovy.lang.", "java.lang.invoke.");

  private static final StackWalker WALKER =
      StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

  /** A test the code gives no other name: shown by its own. */
  public Caller(Class<?> type, String name, String signature, Optional<String> selector) {
    this(type, type, name, signature, selector, Optional.empty());
  }

  /** The id a saved counterexample goes under: class and signature. */
  public String id() {
    return running.getName() + "#" + signature;
  }

  /**
   * The test as a failure's header names it: its name, then the name its framework shows, quoted
   * and escaped as a Java string, when the code gives one: {@code keepsSize ("sorting keeps every
   * element")}.
   */
  public String shown() {
    return name + display.map(shown -> " (" + Show.quoted(shown) + ")").orElse("");
  }

  /**
   * The property as events and commands name it: its class from the outermost, without the package,
   * then its name: {@code NestedTest$Inner$Deeper#keepsSizeDeep}, so two classes {@code Inner} in
   * different outer classes don't share one.
   */
  public String property() {
    Class<?> outermost = running;
    while (outermost.getEnclosingClass() != null) {
      outermost = outermost.getEnclosingClass();
    }
    // the outermost class's package is what its name has before its simple name
    int pkg = outermost.getName().length() - outermost.getSimpleName().length();
    return running.getName().substring(pkg) + "#" + name;
  }

  /** The test calling proptastic now, found on the current thread's stack. */
  public static Caller find() {
    var library = Caller.class.getProtectionDomain().getCodeSource();
    var frames =
        WALKER.walk(stream ->
            stream.filter(frame -> !ours(frame, library) && !runtime(frame)).limit(256).toList());
    if (frames.isEmpty()) {
      return new Caller(Object.class, "property", "property()", Optional.empty());
    }
    return frames.stream()
        .filter(Caller::isTest)
        .findFirst()
        .map(Caller::test)
        .or(() -> frames.stream().filter(Caller::isLambda).findFirst().map(Caller::lambda))
        .orElseGet(() -> plain(frames.get(0)));
  }

  private static boolean ours(StackFrame frame, Object library) {
    var source = frame.getDeclaringClass().getProtectionDomain().getCodeSource();
    return (library != null && Objects.equals(source, library))
        || (library == null && frame.getClassName().startsWith("io.proptastic."));
  }

  private static boolean runtime(StackFrame frame) {
    return RUNTIME.stream().anyMatch(prefix -> frame.getClassName().startsWith(prefix));
  }

  private static boolean isTest(StackFrame frame) {
    return method(frame)
        .map(method ->
            Arrays.stream(method.getAnnotations())
                .map(annotation -> annotation.annotationType().getSimpleName())
                .anyMatch(name -> TESTS.contains(name) || name.equals(FEATURE)))
        .orElse(false);
  }

  /** A Kotlin lambda's body, as Kotest runs a test: {@code invokeSuspend} in a nested class. */
  private static boolean isLambda(StackFrame frame) {
    return frame.getMethodName().equals("invokeSuspend")
        && frame.getDeclaringClass().getEnclosingClass() != null;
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

  /** A marked test: named as its framework names it, and run alone by that name. */
  private static Caller test(StackFrame frame) {
    var type = frame.getDeclaringClass();
    Class<?> running =
        method(frame)
            .<Class<?>>map(test -> RunningTest.of(type, test.getAnnotations()))
            .orElse(type);
    var feature = method(frame).flatMap(Caller::featureName);
    if (feature.isPresent()) {
      var name = feature.get();
      return new Caller(type, running, name, name + "()", Optional.of(name), Optional.empty());
    }
    var name = frame.getMethodName();
    return new Caller(
        type,
        running,
        name,
        signature(frame),
        Optional.of(name),
        method(frame).flatMap(Caller::display));
  }

  /**
   * The name a test's framework shows for {@code method}, where the code gives one: JUnit's
   * {@code @DisplayName}'s value, or a TestNG {@code @Test}'s description; none when it's blank. By
   * their simple names, as tests are found, so no framework is needed here. A name JUnit's {@code
   * DisplayNameGenerator} makes isn't given in the code, and isn't shown.
   */
  static Optional<String> display(Method method) {
    for (Annotation annotation : method.getAnnotations()) {
      var simple = annotation.annotationType().getSimpleName();
      var said =
          simple.equals(DISPLAY_NAME)
              ? element(annotation, "value")
              : simple.equals("Test") ? element(annotation, DESCRIPTION) : Optional.<String>empty();
      if (said.filter(text -> !text.isBlank()).isPresent()) {
        return said;
      }
    }
    return Optional.empty();
  }

  /**
   * The text of {@code annotation}'s element {@code named}, when it has one: a name's, a string.
   */
  private static Optional<String> element(Annotation annotation, String named) {
    try {
      return Optional.of(
          String.valueOf(annotation.annotationType().getMethod(named).invoke(annotation)));
    } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
      return Optional.empty();
    }
  }

  /** Spock's name for a feature method, {@code sort keeps the size}, when it's one. */
  private static Optional<String> featureName(Method method) {
    for (Annotation annotation : method.getAnnotations()) {
      if (annotation.annotationType().getSimpleName().equals(FEATURE)) {
        try {
          return Optional.of(
              String.valueOf(annotation.annotationType().getMethod("name").invoke(annotation)));
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
          return Optional.empty();
        }
      }
    }
    return Optional.empty();
  }

  /**
   * A Kotlin test lambda: its name isn't on the stack, so it's named by its spec's file and line,
   * {@code SortSpec.kt:11}, and a rerun runs its spec.
   */
  private static Caller lambda(StackFrame frame) {
    Class<?> spec = frame.getDeclaringClass();
    while (spec.getEnclosingClass() != null) {
      spec = spec.getEnclosingClass();
    }
    var place = where(frame);
    return new Caller(spec, place, place, Optional.empty());
  }

  /**
   * The nearest method outside proptastic, as a plain {@code main} calls {@code .check}: by its
   * line too, {@code main (Shop.java:12)}, so two properties in one method aren't one id.
   */
  private static Caller plain(StackFrame frame) {
    var name = frame.getMethodName();
    return new Caller(
        frame.getDeclaringClass(),
        name + " (" + where(frame) + ")",
        signature(frame) + ":" + frame.getLineNumber(),
        Optional.of(name));
  }

  /** {@code SortSpec.kt:11}, or the class's name where the file isn't known. */
  private static String where(StackFrame frame) {
    var file = frame.getFileName();
    var at = file == null ? frame.getDeclaringClass().getSimpleName() : file;
    return at + ":" + frame.getLineNumber();
  }

  /**
   * A place in the test's source: {@code path}, the file under its source root as the class's
   * package names it, {@code com/example/SortTest.java}, and {@code line}.
   */
  @Internal
  public record Place(String path, int line) {}

  /**
   * Where the chain being built was started: the nearest frame outside proptastic and the Groovy
   * runtime, as {@code forAll(…)} is called from the test. Empty where the class file has no source
   * file or line, as compiled without debug information.
   */
  public static Optional<Place> place() {
    var library = Caller.class.getProtectionDomain().getCodeSource();
    return WALKER
        .walk(
            stream -> stream.filter(frame -> !ours(frame, library) && !runtime(frame)).findFirst())
        .filter(frame -> frame.getFileName() != null && frame.getLineNumber() > 0)
        .map(frame -> new Place(path(frame), frame.getLineNumber()));
  }

  private static String path(StackFrame frame) {
    var pkg = frame.getDeclaringClass().getPackageName();
    return (pkg.isEmpty() ? "" : pkg.replace('.', '/') + "/") + frame.getFileName();
  }

  private static String signature(StackFrame frame) {
    return frame.getMethodName()
        + Arrays.stream(frame.getMethodType().parameterArray())
            .map(Class::getName)
            .collect(Collectors.joining(",", "(", ")"));
  }
}
