package io.proptastic;

import io.proptastic.core.Lambdas;
import java.io.Serializable;
import java.lang.invoke.MethodHandleInfo;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/// `any(T.class)`: a domain found from the type, whose record components can each be given a domain
/// of their own: `any(Trade.class).with(Trade::quantity, integers().atLeast(1))`.
public final class AnyDomain<T> extends Domain<T> {
  /// A record's component, named by its accessor: `Trade::quantity`.
  @FunctionalInterface
  public interface Component<R extends Record, C> extends Serializable {
    /// The component's value in `record`.
    C of(R record);
  }

  private final Class<T> type;

  /// Each record's overridden components, by name.
  private final Map<Class<?>, Map<String, Domain<?>>> overrides;

  private final Domain<?> made;

  AnyDomain(Class<T> type) {
    this(type, Map.of());
  }

  private AnyDomain(Class<T> type, Map<Class<?>, Map<String, Domain<?>>> overrides) {
    this.type = type;
    this.overrides = overrides;
    this.made = ByType.of(type, overrides);
  }

  /// This domain with `component` drawn from `domain`, wherever its record is drawn, however deep:
  /// `any(Order.class).with(Line::quantity, integers().atLeast(1))`.
  ///
  /// ```java
  /// record Line(String sku, int quantity) {}
  ///
  /// forAll(any(Line.class).with(Line::quantity, integers().atLeast(1)))
  ///     .check(line -> assertTrue(line.quantity() >= 1));
  /// ```
  public <R extends Record, C> AnyDomain<T> with(
      Component<R, C> component, Domain<? extends C> domain) {
    Objects.requireNonNull(domain);
    var named = named(component);
    return overridden(named.record(), named.name(), domain);
  }

  /// This domain with a Kotlin data class's `property` drawn from `domain`: the way in for
  /// proptastic-kotlin's `.with(Line::quantity, …)`, which names the property by Kotlin's own
  /// `KProperty1`, so Java's API stays as it is (decision 44).
  AnyDomain<T> withProperty(Class<?> owner, String property, Domain<?> domain) {
    Objects.requireNonNull(domain);
    var component =
        Kotlin.componentOf(owner, property)
            .orElseThrow(() ->
                new IllegalArgumentException(
                    "with() names a data class's property, such as Line::quantity, but "
                        + owner.getSimpleName()
                        + "."
                        + property
                        + " isn't one"));
    return overridden(owner, component, domain);
  }

  private AnyDomain<T> overridden(Class<?> owner, String component, Domain<?> domain) {
    var copy = new LinkedHashMap<Class<?>, Map<String, Domain<?>>>();
    overrides.forEach((record, each) -> copy.put(record, new LinkedHashMap<>(each)));
    copy.computeIfAbsent(owner, record -> new LinkedHashMap<>()).put(component, domain);
    return new AnyDomain<>(type, copy);
  }

  private record Named(Class<?> record, String name) {}

  /// The record and component an accessor reference names; refused for any other lambda.
  private static Named named(Component<?, ?> component) {
    var lambda =
        Lambdas.serialized(Objects.requireNonNull(component))
            .orElseThrow(() -> notAComponent("a lambda proptastic can't read"));
    try {
      var owner = Lambdas.owner(lambda, component.getClass());
      var name = lambda.getImplMethodName();
      boolean accessor =
          lambda.getImplMethodKind() == MethodHandleInfo.REF_invokeVirtual
              && owner.isRecord()
              && Arrays.stream(owner.getRecordComponents())
                  .anyMatch(each -> each.getName().equals(name));
      if (!accessor) {
        throw notAComponent(owner.getSimpleName() + "." + name);
      }
      return new Named(owner, name);
    } catch (ClassNotFoundException e) {
      throw notAComponent(lambda.getImplClass());
    }
  }

  private static IllegalArgumentException notAComponent(String what) {
    return new IllegalArgumentException(
        "with() names a record's component by its accessor, such as Trade::quantity, but was given "
            + what);
  }

  @Override
  @SuppressWarnings("unchecked")
  T drawFrom(Source source) {
    return (T) source.draw(made);
  }

  @Override
  String shape() {
    return made.shape();
  }

  @Override
  int cases() {
    return made.cases();
  }
}
