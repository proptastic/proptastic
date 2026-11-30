package io.proptastic;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Kotlin's classes as {@code any(…)} draws them, read by their shape, as the compiler writes it,
 * with no Kotlin library needed: a {@code data class} is its {@code component1()} to {@code
 * componentN()} and the constructor that takes them, in order; an {@code object} is its one
 * instance, {@code INSTANCE}. A sealed class needs nothing here: the JVM's own sealed classes are
 * what Kotlin compiles one to.
 */
final class Kotlin {
  private Kotlin() {}

  /** What Kotlin marks every class it compiles with. */
  private static final String METADATA = "kotlin.Metadata";

  /** A data class's parts: its components, in order, and the constructor that takes them. */
  record Data(List<Method> components, Constructor<?> constructor) {}

  /** {@code type}'s parts, when it's a Kotlin data class. */
  static Optional<Data> data(Class<?> type) {
    if (!compiledByKotlin(type) || Modifier.isAbstract(type.getModifiers())) {
      return Optional.empty();
    }
    var components = new ArrayList<Method>();
    for (int n = 1; ; n++) {
      var component = method(type, "component" + n);
      if (component.isEmpty()) {
        break;
      }
      components.add(component.get());
    }
    if (components.isEmpty()) {
      return Optional.empty();
    }
    var types = components.stream().map(Method::getReturnType).toArray(Class<?>[]::new);
    try {
      var constructor = type.getDeclaredConstructor(types);
      constructor.setAccessible(true);
      return Optional.of(new Data(List.copyOf(components), constructor));
    } catch (NoSuchMethodException | RuntimeException e) {
      return Optional.empty();
    }
  }

  /** {@code type}'s one instance, when it's a Kotlin {@code object}. */
  static Optional<Object> object(Class<?> type) {
    if (!compiledByKotlin(type)) {
      return Optional.empty();
    }
    try {
      var instance = type.getDeclaredField("INSTANCE");
      boolean itself = Modifier.isStatic(instance.getModifiers()) && instance.getType() == type;
      return itself ? Optional.ofNullable(instance.get(null)) : Optional.empty();
    } catch (ReflectiveOperationException | RuntimeException e) {
      return Optional.empty();
    }
  }

  private static boolean compiledByKotlin(Class<?> type) {
    return Arrays.stream(type.getAnnotations())
        .anyMatch(annotation -> annotation.annotationType().getName().equals(METADATA));
  }

  private static Optional<Method> method(Class<?> type, String name) {
    try {
      return Optional.of(type.getMethod(name));
    } catch (NoSuchMethodException e) {
      return Optional.empty();
    }
  }
}
