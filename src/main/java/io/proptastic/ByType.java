package io.proptastic;

import io.proptastic.core.Opened;
import io.proptastic.core.Spans;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/// `any(T.class)`: a domain found from a type by reflection. Primitives and their boxes, strings,
/// enums, records component by component, and sealed interfaces and classes as a `oneOf` of the
/// subtypes they permit, in the order the `permits` clause names them (decision 84), the first the
/// simplest. `List`, `Set`, `Map` and `Optional` components are drawn from their type arguments.
///
/// A type may reach itself, as `record Add(Expr left, Expr right) implements Expr` does: it is then
/// drawn through a back reference. A draw is a level deeper each time it comes back into a type
/// it's in already, whichever of the types that hold each other that is. Past {@value #DEEP} levels
/// a sealed type draws only the subtypes that can't reach it again, an optional of it is empty, and
/// a collection of it draws a quarter as many at each level, so every draw ends. A record that
/// holds itself with no way to stop is refused when the domain is made.
final class ByType {
  /// How deep a recursive draw goes before a sealed type picks only the subtypes that end it.
  static final int DEEP = 4;

  /// The types being made, outermost first: one met again is drawn through a back reference.
  private final Map<Class<?>, BackReference> making = new LinkedHashMap<>();

  /// Where the current draw is, on each thread.
  private final ThreadLocal<Inside> inside = ThreadLocal.withInitial(Inside::new);

  /// The types back references were handed out to while making the domain in hand.
  private Set<Class<?>> reachedBack = new LinkedHashSet<>();

  /// Each record's components given their own domains, by name.
  private final Map<Class<?>, Map<String, Domain<?>>> overrides;

  /// The overrides a component was drawn from: any other names one the type never reaches.
  private final Set<String> used = new LinkedHashSet<>();

  private ByType(Map<Class<?>, Map<String, Domain<?>>> overrides) {
    this.overrides = overrides;
  }

  static Domain<?> of(Type type) {
    return of(type, Map.of());
  }

  /// `type`'s domain with `overrides`; refused if one names a component never drawn.
  static Domain<?> of(Type type, Map<Class<?>, Map<String, Domain<?>>> overrides) {
    var byType = new ByType(overrides);
    var made = byType.domain(type);
    overrides.forEach((record, components) ->
        components.keySet().stream()
            .map(name -> record.getSimpleName() + "::" + name)
            .filter(name -> !byType.used.contains(name))
            .findFirst()
            .ifPresent(name -> {
              throw new IllegalArgumentException(
                  name + " is never drawn: " + type.getTypeName() + " doesn't hold one");
            }));
    return made;
  }

  /// The types a draw is inside, and how deep: the times it came back into one it was in already.
  /// Every type counts, not only the first, or types that hold each other would grow with their
  /// number: a ring of ten, each holding the next twice, would hardly end.
  private static final class Inside {
    private final Map<Class<?>, Integer> times = new HashMap<>();
    private int depth;

    /// A value of `type` from `domain`, `type` one level deeper where it `counts` and the draw is
    /// inside one already.
    <T> T draw(Source source, Class<?> type, Domain<T> domain, boolean counts) {
      int deeper = counts && times.getOrDefault(type, 0) > 0 ? 1 : 0;
      times.merge(type, 1, Integer::sum);
      depth += deeper;
      try {
        return source.draw(domain);
      } finally {
        depth -= deeper;
        times.merge(type, -1, Integer::sum);
      }
    }
  }

  /// A type met again while it is being made: drawn by its domain once that's made.
  private static final class BackReference extends Domain<Object> {
    private final Class<?> type;
    private @Nullable Domain<?> made;

    BackReference(Class<?> type) {
      this.type = type;
    }

    @Override
    Object drawFrom(Source source) {
      return source.draw(Objects.requireNonNull(made));
    }

    @Override
    String shape() {
      return "back(" + type.getName() + ")";
    }
  }

  private Domain<?> domain(Type type) {
    if (type instanceof WildcardType wildcard) {
      return domain(wildcard.getUpperBounds()[0]);
    }
    if (type instanceof ParameterizedType parameterized) {
      return parameterized(parameterized);
    }
    if (!(type instanceof Class<?> raw)) {
      throw new IllegalArgumentException("can't draw a " + type.getTypeName());
    }
    return ofClass(raw);
  }

  /// A collection or an optional, from its type arguments; any other generic type by its class.
  private Domain<?> parameterized(ParameterizedType parameterized) {
    var raw = (Class<?>) parameterized.getRawType();
    Type[] args = parameterized.getActualTypeArguments();
    if (raw == Optional.class) {
      var value = tracked(() -> domain(args[0]));
      var optional = Proptastic.optionals(value.domain());
      return value.reachesOut() ? ending(optional) : optional;
    }
    if (raw == List.class || raw == Set.class || raw == Map.class) {
      var collection = tracked(() -> collection(raw, args));
      return collection.reachesBack()
          ? shortening((SizedDomain<?, ?>) collection.domain())
          : collection.domain();
    }
    return domain(raw);
  }

  private SizedDomain<?, ?> collection(Class<?> raw, Type[] args) {
    if (raw == List.class) {
      return Proptastic.lists(domain(args[0]));
    }
    return raw == Set.class
        ? Proptastic.sets(domain(args[0]))
        : Proptastic.maps(domain(args[0]), domain(args[1]));
  }

  /// A domain; whether making it handed out a back reference, to itself or a type it holds or is
  /// held by; and whether one was to a type still being made: whether it can reach that again.
  private record Made(Domain<?> domain, boolean reachesBack, boolean reachesOut) {}

  /// Makes a domain, noting the types it reached back to, and keeps those noted before.
  private Made tracked(Supplier<Domain<?>> make) {
    var before = reachedBack;
    reachedBack = new LinkedHashSet<>();
    var domain = make.get();
    var reached = reachedBack;
    before.addAll(reached);
    reachedBack = before;
    return new Made(domain, !reached.isEmpty(), reached.stream().anyMatch(making::containsKey));
  }

  /// An optional of a type that reaches one still being made: past [#DEEP] levels it's empty, from
  /// no choice. Two in one record, a tree's left and right, would else grow without end.
  private Domain<Optional<?>> ending(Domain<? extends Optional<?>> optional) {
    return Domain.of(
        optional.shape(),
        source -> inside.get().depth >= DEEP ? Optional.empty() : source.draw(optional));
  }

  /// A collection of a type that reaches itself, a quarter as many on average at each level deep,
  /// so a tree's expected size is finite: 7 at the top, then under 2, then under 1.
  private Domain<?> shortening(SizedDomain<?, ?> collection) {
    var byLevel = new Domain<?>[DEEP];
    for (int level = 0; level < DEEP; level++) {
      byLevel[level] =
          collection.averageSize((SizedDomain.MORE / (1 - SizedDomain.MORE)) / (1 << (2 * level)));
    }
    return Domain.of(
        collection.shape() + "~deep",
        source -> source.draw(byLevel[Math.min(inside.get().depth, DEEP - 1)]));
  }

  private Domain<?> ofClass(Class<?> raw) {
    var scalar = Scalars.BY_TYPE.get(raw);
    if (scalar != null) {
      return scalar.get();
    }
    if (raw.isArray() && raw.getComponentType().isPrimitive()) {
      return Scalars.array(raw, domain(raw.getComponentType()));
    }
    if (raw.isEnum()) {
      return Proptastic.elements(raw.getEnumConstants());
    }
    var back = making.get(raw);
    if (back != null) {
      reachedBack.add(raw);
      return back;
    }
    var object = Kotlin.object(raw);
    if (object.isPresent()) {
      return Proptastic.elements(object.get());
    }
    if (raw.isRecord() || raw.isSealed() || Kotlin.data(raw).isPresent()) {
      return withBackReference(raw, true);
    }
    throw notDrawable(raw);
  }

  /// A record's or a sealed type's domain, made with a back reference for it to meet itself by.
  /// `counts` is whether coming back into it is a level deeper: not for a sealed type's subtype, as
  /// the sealed type counted already.
  private Domain<?> withBackReference(Class<?> raw, boolean counts) {
    var reference = new BackReference(raw);
    making.put(raw, reference);
    try {
      var made =
          raw.isRecord()
              ? record(raw.asSubclass(Record.class))
              : raw.isSealed() ? sealed(raw) : data(raw, Kotlin.data(raw).orElseThrow());
      reference.made = entering(raw, made, true);
      return entering(raw, made, counts);
    } finally {
      making.remove(raw);
    }
  }

  private <T> Domain<T> entering(Class<?> raw, Domain<T> made, boolean counts) {
    return Domain.of(
        made.shape(), made.cases(), source -> inside.get().draw(source, raw, made, counts));
  }

  private static IllegalArgumentException notDrawable(Class<?> raw) {
    if (raw == List.class || raw == Set.class || raw == Map.class || raw == Optional.class) {
      return new IllegalArgumentException(
          "a raw "
              + raw.getSimpleName()
              + " can't be drawn: say its element type, or use "
              + raw.getSimpleName().toLowerCase(Locale.ROOT)
              + "s(…)");
    }
    return new IllegalArgumentException(
        "no domain for "
            + raw.getName()
            + ": a record, an enum, a sealed type or a Kotlin data class can be drawn by type; for another, combine"
            + " one with domain(…, constructor) or domain(source -> …)");
  }

  /// A record, each component drawn as its type says, in order.
  private <R extends Record> Domain<R> record(Class<R> type) {
    RecordComponent[] components = type.getRecordComponents();
    var domains = new Domain<?>[components.length];
    var types = new Class<?>[components.length];
    for (int i = 0; i < components.length; i++) {
      domains[i] = component(type, components[i].getName(), components[i].getGenericType());
      types[i] = components[i].getType();
    }
    return constructed("record", type, domains, canonical(type, types));
  }

  /// A Kotlin data class, each component drawn as its type says, in order, as a record is.
  private Domain<?> data(Class<?> type, Kotlin.Data data) {
    var domains = new Domain<?>[data.components().size()];
    for (int i = 0; i < domains.length; i++) {
      var component = data.components().get(i);
      domains[i] = component(type, component.getName(), component.getGenericReturnType());
    }
    return constructed("data", type, domains, data.constructor());
  }

  /// A value of `type` made by `constructor` from a value of each of `domains`.
  private static <T> Domain<T> constructed(
      String kind, Class<?> type, Domain<?>[] domains, Constructor<T> constructor) {
    var shape =
        kind
            + "("
            + type.getName()
            + ":"
            + String.join(",", java.util.Arrays.stream(domains).map(Domain::shape).toList())
            + ")";
    return Domain.record(
        shape,
        source -> {
          var args = new Object[domains.length];
          for (int i = 0; i < args.length; i++) {
            args[i] = source.draw(Spans.Label.FIELD, domains[i]);
          }
          return make(constructor, args);
        });
  }

  /// A record component's domain: its override, or else its type's, refused if it is the record
  /// itself with no way to stop.
  private Domain<?> component(Class<?> type, String name, Type generic) {
    var overridden = overrides.getOrDefault(type, Map.of()).get(name);
    if (overridden != null) {
      used.add(type.getSimpleName() + "::" + name);
      return overridden;
    }
    var domain = domain(generic);
    if (domain instanceof BackReference back && !back.type.isSealed()) {
      throw new IllegalArgumentException(
          type.getSimpleName()
              + "."
              + name
              + " is a "
              + back.type.getSimpleName()
              + ", which holds itself with no way to stop: make it an Optional, a List, or a"
              + " sealed type that permits one that doesn't");
    }
    return domain;
  }

  /// A sealed type: one of the subtypes it permits, each drawn as its type says, the first the
  /// simplest. Past [#DEEP] levels, only those that can't reach a type being drawn are picked.
  private Domain<?> sealed(Class<?> type) {
    var permitted = PermittedOrder.of(type);
    var all = new ArrayList<Domain<?>>();
    var ending = new ArrayList<Domain<?>>();
    for (var subtype : permitted) {
      var each = tracked(() -> subtype(subtype));
      if (!each.reachesOut()) {
        ending.add(each.domain());
      }
      all.add(each.domain());
    }
    if (ending.isEmpty()) {
      throw new IllegalArgumentException(
          type.getSimpleName()
              + " permits no subtype that ends a draw: each holds a "
              + type.getSimpleName()
              + " again, so permit one that doesn't");
    }
    var any = oneOf(all);
    var ends = oneOf(ending);
    return Domain.of(
        "sealed(" + type.getName() + ":" + any.shape() + ")",
        any.cases(),
        source -> source.draw(inside.get().depth >= DEEP ? ends : any));
  }

  /// A sealed type's subtype: as its type says, but no level deeper of its own.
  private Domain<?> subtype(Class<?> type) {
    boolean holdsOthers = type.isRecord() || type.isSealed() || Kotlin.data(type).isPresent();
    return holdsOthers && !making.containsKey(type) ? withBackReference(type, false) : domain(type);
  }

  private static Domain<Object> oneOf(List<Domain<?>> parts) {
    return Proptastic.<Object>oneOf(parts.toArray(new Domain<?>[0]));
  }

  private static <R extends Record> Constructor<R> canonical(Class<R> type, Class<?>[] types) {
    try {
      var constructor = type.getDeclaredConstructor(types);
      Opened.open(constructor, type);
      return constructor;
    } catch (NoSuchMethodException e) {
      throw new IllegalStateException("no canonical constructor for " + type.getName(), e);
    }
  }

  private static <T> T make(Constructor<T> constructor, Object[] args) {
    var type = constructor.getDeclaringClass();
    try {
      return constructor.newInstance(args);
    } catch (InvocationTargetException e) {
      // a compact constructor refused the values: an input the property isn't about
      throw new Source.Rejected(
          type.getSimpleName() + "'s constructor",
          type.getSimpleName() + " refused " + e.getCause());
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }
}
