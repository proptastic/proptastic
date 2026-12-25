package io.proptastic.core;

import io.proptastic.Internal;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Values as a failure names them, twice over:
 *
 * <ul>
 *   <li>{@link #of}, for people: {@code xs = [0, 0]}, {@code new Trade("|", 5L, Side.BUY)};
 *   <li>{@link #source}, as Java source to paste into {@code .example(…)}: {@code List.of(0, 0)}. A
 *       value proptastic can't spell, or one holding such a value, has none.
 * </ul>
 *
 * People read numbers as written: {@code 50}, {@code NaN}; source spells them as Java does, {@code
 * 50L}, {@code Double.NaN}. An {@code int} or a {@code long} at or near its type's bound is named
 * by it in both, {@code Integer.MIN_VALUE}, and one within one of a power of two is in hex, {@code
 * 0xFFFF_FFFF}; {@link #raw} writes each in decimal, as it is. Both quote and escape strings,
 * {@code "a\n"}. A nested record or enum is named from its top-level class, {@code Trade.Side.BUY},
 * so the source compiles wherever that class is imported; {@link #in} names those nested in the
 * test's own class as the test itself would, {@code Side.BUY}.
 *
 * <p>Given a width, a value too wide for it breaks as google-java-format breaks a call: each
 * argument or element on a line of its own, four spaces further in, the closing bracket after the
 * last. It is still the same source, so a pin line broken over lines still compiles.
 */
@Internal
public final class Show {
  private static final Show ANYWHERE = new Show(Object.class, new IdentityHashMap<>(), false);

  /** Values as written anywhere, each type named from its top-level class. */
  public static Show anywhere() {
    return ANYWHERE;
  }

  /** The test's top-level class, whose nested types go by their names inside it. */
  private final Class<?> home;

  /**
   * Values a domain said how to write, {@code .writtenAs(…)}, by the value itself (decision 95).
   */
  private final IdentityHashMap<Object, ? extends Supplier<String>> written;

  /** Whether a person's whole numbers are written in decimal, as they are, never by a bound. */
  private final boolean raw;

  private Show(
      Class<?> home, IdentityHashMap<Object, ? extends Supplier<String>> written, boolean raw) {
    this.home = home;
    this.written = written;
    this.raw = raw;
  }

  /** Values as the test {@code test} would write them. */
  public static Show in(Class<?> test) {
    return new Show(topLevel(test), new IdentityHashMap<>(), false);
  }

  /**
   * This, showing every whole number in decimal, as it is, {@code 2147483647} where people read
   * {@code Integer.MAX_VALUE}: for what a program reads, an event's values.
   */
  public Show raw() {
    return new Show(home, written, true);
  }

  /**
   * This, writing each value in {@code forms}, found by the value itself rather than its {@code
   * equals}, as its form says: the values a domain with {@code .writtenAs(…)} drew. A form that
   * throws leaves its value with no source form.
   */
  public Show writing(IdentityHashMap<Object, ? extends Supplier<String>> forms) {
    return new Show(home, forms, raw);
  }

  /**
   * For people: lists and sets in brackets, maps as {@code {k=v}}, numbers as written, the rest as
   * source.
   */
  public static String of(@Nullable Object value) {
    return ANYWHERE.value(value);
  }

  /** As Java source, or empty if the value, or anything in it, has no source form. */
  public static Optional<String> source(@Nullable Object value) {
    return ANYWHERE.code(value);
  }

  /** {@link #of}, as this test names types. */
  public String value(@Nullable Object value) {
    return flat(shown(value));
  }

  /** {@link #value}, broken over lines when it passes {@code width} from {@code column}. */
  public String value(@Nullable Object value, int column, int width) {
    return render(shown(value), column, 0, width);
  }

  /**
   * {@link #value(Object, int, int)} with the parts at {@code ways} left out, each as {@code _}, as
   * a pattern leaves them out: {@code [_, _, 0]}, {@code new Trade(_, _, 2441, 879756)}. A way is
   * the place of an item in each bracket in turn, as {@link #differs} gives it.
   */
  public String value(@Nullable Object value, List<int[]> ways, int column, int width) {
    return render(elided(shown(value), ways, 0), column, 0, width);
  }

  /** {@code node} with the items at {@code ways}, read from {@code depth} on, as {@code _}. */
  private static Node elided(Node node, List<int[]> ways, int depth) {
    if (!(node instanceof Call call)) {
      return node;
    }
    var items = new ArrayList<Node>();
    for (int place = 0; place < call.items().size(); place++) {
      var inside = new ArrayList<int[]>();
      boolean out = false;
      for (var way : ways) {
        // every way reaching here goes deeper than `depth`
        if (way[depth] == place) {
          out |= way.length == depth + 1;
          inside.add(way);
        }
      }
      items.add(out ? new Text("_") : elided(call.items().get(place), inside, depth + 1));
    }
    return new Call(call.open(), items, call.close());
  }

  /**
   * Where {@code other} differs from {@code value}, as people read them: the place of an item in
   * each bracket in turn, down to the innermost item that holds every difference, none when it's
   * the whole; null when they read the same.
   */
  public int @Nullable [] differs(@Nullable Object value, @Nullable Object other) {
    var way = differs(shown(value), shown(other));
    return way == null ? null : way.stream().mapToInt(Integer::intValue).toArray();
  }

  private static @Nullable List<Integer> differs(Node node, Node other) {
    if (!(node instanceof Call call && other instanceof Call call2 && alike(call, call2))) {
      return flat(node).equals(flat(other)) ? null : List.of();
    }
    List<Integer> found = null;
    for (int place = 0; place < call.items().size(); place++) {
      var inner = differs(call.items().get(place), call2.items().get(place));
      if (inner != null) {
        if (found != null) {
          return List.of();
        }
        found = new ArrayList<>();
        found.add(place);
        found.addAll(inner);
      }
    }
    return found;
  }

  /** Whether two calls open and close alike, around as many items. */
  private static boolean alike(Call call, Call other) {
    return flat(blank(call)).equals(flat(blank(other)));
  }

  /** {@code call} with each item as {@code _}, so it reads as how it opens and closes. */
  private static Node blank(Call call) {
    return new Call(
        call.open(), call.items().stream().<Node>map(item -> new Text("_")).toList(), call.close());
  }

  /**
   * The part of {@code value} at {@code way}, as people read it; empty where there's none, as a
   * value of another shape has other items.
   */
  public Optional<String> item(@Nullable Object value, int[] way) {
    Node node = shown(value);
    for (int place : way) {
      if (!(node instanceof Call call) || place >= call.items().size()) {
        return Optional.empty();
      }
      node = call.items().get(place);
    }
    return Optional.of(flat(node));
  }

  /**
   * Whether the part of {@code value} at {@code way}, as {@link #differs} gives it, can be left
   * out: an item in brackets, but not the whole, nor a map's entry, whose key says which it is.
   */
  public boolean elidable(@Nullable Object value, int[] way) {
    if (way.length == 0) {
      return false;
    }
    Node node = shown(value);
    for (int place : way) {
      if (!(node instanceof Call call) || call.close().isEmpty() || place >= call.items().size()) {
        return false;
      }
      node = call.items().get(place);
    }
    return !(node instanceof Call entry && entry.close().isEmpty());
  }

  /** {@link #source}, as this test names types. */
  public Optional<String> code(@Nullable Object value) {
    return spelled(value).map(Show::flat);
  }

  /**
   * The pin line for {@code values}, {@code .example(List.of(0, 0))}, broken over lines when it
   * passes {@code width}; empty if a value has no source form.
   */
  public Optional<String> example(Object[] values, int width) {
    return example(values, List.of(), width);
  }

  /**
   * {@link #example(Object[], int)}, each value after a block comment naming its draw when there
   * are two or more and {@code names} has one for it, at its place, so a reader needn't count
   * positions: the low draw's 1 after a comment saying {@code low}. A draw with no name, null, has
   * no comment. A block comment is valid Java and Kotlin, so the line still compiles where it's
   * pasted.
   */
  public Optional<String> example(
      Object[] values, List<? extends @Nullable String> names, int width) {
    boolean named = values.length > 1 && names.size() == values.length;
    var args = new ArrayList<Node>();
    for (int i = 0; i < values.length; i++) {
      var spelled = spelled(values[i]);
      if (spelled.isEmpty()) {
        return Optional.empty();
      }
      var name = named ? names.get(i) : null;
      args.add(name != null ? commented(name, spelled.get()) : spelled.get());
    }
    return Optional.of(render(new Call(".example(", args, ")"), 0, 0, width));
  }

  /** {@code node} after a block comment saying {@code name}. */
  private static Node commented(String name, Node node) {
    var comment = "/* " + name + " */ ";
    if (node instanceof Call call) {
      return new Call(comment + call.open(), call.items(), call.close());
    }
    return new Text(comment + ((Text) node).text());
  }

  /** A value's form: a literal, or a call whose items may break over lines. */
  private sealed interface Node permits Text, Call {}

  private record Text(String text) implements Node {}

  /** A call or a bracket, {@code open} items {@code close}; a map entry has one item, no close. */
  private record Call(String open, List<Node> items, String close) implements Node {}

  private static String flat(Node node) {
    if (node instanceof Call call) {
      return call.open()
          + call.items().stream().map(Show::flat).collect(Collectors.joining(", "))
          + call.close();
    }
    return ((Text) node).text();
  }

  /**
   * {@code node} starting at {@code column} of a line indented {@code indent}: flat if it fits in
   * {@code width}, else each item on its own line, four spaces further in than the line it opens.
   */
  private static String render(Node node, int column, int indent, int width) {
    var flat = flat(node);
    if (column + flat.length() <= width || !(node instanceof Call call) || !breaks(call)) {
      return flat;
    }
    if (call.close().isEmpty()) {
      // a map entry, key= then its value: the value breaks, not the line after the key
      var open = call.open();
      return open + render(call.items().get(0), column + open.length(), indent, width);
    }
    int inner = indent + 4;
    var pad = " ".repeat(inner);
    return call.open()
        + call.items().stream()
            .map(item -> "\n" + pad + render(item, inner, inner, width))
            .collect(Collectors.joining(","))
        + call.close();
  }

  /** Whether breaking a call shortens it: not when it holds nothing, or one literal alone. */
  private static boolean breaks(Call call) {
    return call.items().size() > 1
        || (call.items().size() == 1 && call.items().get(0) instanceof Call);
  }

  /** A value as people read it; a null, such as a record's component left out, as {@code null}. */
  private Node shown(@Nullable Object value) {
    if (value == null) {
      return new Text("null");
    }
    if (stateful(value)) {
      return shownStep(value);
    }
    // a byte string reads as its hex, which plain(…) gives it (decision 93)
    if (value instanceof List<?> || value instanceof Set<?> || isArrayButBytes(value)) {
      return new Call("[", items(value).stream().map(this::shown).toList(), "]");
    }
    if (value instanceof Map<?, ?> map) {
      return shownMap(map);
    }
    if (value instanceof Optional<?> optional) {
      return optional
          .<Node>map(inner -> new Call("Optional.of(", List.of(shown(inner)), ")"))
          .orElse(new Text("Optional.empty()"));
    }
    if (value instanceof Record record && opened(record)) {
      return shownRecord(record);
    }
    return new Text(plain(value));
  }

  /** Whether {@code value} is a step, a pin's thread or first steps, or a handle a step drew. */
  private static boolean stateful(Object value) {
    return value instanceof ThreadSteps
        || value instanceof FirstSteps
        || value instanceof Step
        || value instanceof Handle;
  }

  /** {@code new Trade("|", 5, Side.BUY)}, each component as people read it. */
  private Node shownRecord(Record record) {
    return new Call(
        "new " + constructor(record) + "(",
        components(record).stream().map(this::shown).toList(),
        ")");
  }

  private static boolean isArrayButBytes(Object value) {
    return value.getClass().isArray() && !(value instanceof byte[]);
  }

  /** A list's or a set's items, or a primitive array's elements, boxed. */
  private static Collection<?> items(Object value) {
    return value instanceof Collection<?> items ? items : Scalars.elements(value);
  }

  /** A scalar as people read it: a number as written, a date in ISO 8601, else as source. */
  private String plain(Object value) {
    return plainNumber(value, raw)
        .or(() -> Scalars.hex(value))
        .or(() -> TimeSource.plain(value))
        .or(() -> scalar(value))
        // its own words, which may hold what can't be seen, as a string's may
        .orElseGet(() -> visible(String.valueOf(value)));
  }

  /**
   * {@code withdraw(60)}, a step as it's read; {@code thread(…)}, a thread's steps; {@code
   * account1}, a handle a step drew.
   */
  private Node shownStep(Object value) {
    if (value instanceof Handle handle) {
      return new Text(handle.toString());
    }
    if (value instanceof ThreadSteps thread) {
      return new Call("thread(", thread.steps().stream().map(this::shown).toList(), ")");
    }
    if (value instanceof FirstSteps first) {
      return new Call("first(", first.steps().stream().map(this::shown).toList(), ")");
    }
    var step = (Step) value;
    var call = step.name() + "(";
    var kept = step.kept();
    if (kept.size() == 1) {
      // var account1 = open(): the step makes what later steps name
      call = "var " + kept.get(0) + " = " + call;
    }
    var arguments = step.arguments().stream().map(this::shown).toList();
    if (kept.size() > 1) {
      var names = kept.stream().map(Handle::toString).collect(Collectors.joining(", "));
      return new Call(call, arguments, ")  // keeps " + names);
    }
    return new Call(call, arguments, ")");
  }

  /** {@code {k=v, …}}, each value broken over lines as its own node. */
  private Node shownMap(Map<?, ?> map) {
    var entries = new ArrayList<Node>();
    map.forEach((key, entryValue) ->
        entries.add(new Call(value(key) + "=", List.of(shown(entryValue)), "")));
    return new Call("{", entries, "}");
  }

  /**
   * A number as people write it, {@code 50} for {@code 50L}, {@code NaN}, an {@code int} or {@code
   * long} by its bound or in hex unless {@code raw}: none for the rest.
   */
  private static Optional<String> plainNumber(Object value, boolean raw) {
    return raw ? decimal(value) : bounded(value).or(() -> decimal(value));
  }

  /** An {@code int} or a {@code long} as decision 188 writes it for people; none for the rest. */
  private static Optional<String> bounded(Object value) {
    if (value instanceof Integer number) {
      return Optional.of(WholeNumbers.shown(number, WholeNumbers.Width.INT));
    }
    if (value instanceof Long number) {
      return Optional.of(WholeNumbers.shown(number, WholeNumbers.Width.LONG));
    }
    return Optional.empty();
  }

  /**
   * A number as written, {@code 50} for {@code 50L}, {@code NaN}, a double or float as JDK 19
   * writes it on every JDK (decision 195): none for the rest.
   */
  private static Optional<String> decimal(Object value) {
    if (value instanceof Integer
        || value instanceof Long
        || value instanceof Short
        || value instanceof Byte
        || value instanceof java.math.BigInteger) {
      return Optional.of(value.toString());
    }
    if (value instanceof java.math.BigDecimal decimal) {
      return Optional.of(decimal.toPlainString());
    }
    if (value instanceof Double number) {
      return Optional.of(ShortestDecimal.of(number));
    }
    if (value instanceof Float number) {
      return Optional.of(ShortestDecimal.of(number));
    }
    return Optional.empty();
  }

  private Optional<Node> spelled(@Nullable Object value) {
    if (value == null) {
      return Optional.of(new Text("null"));
    }
    if (value instanceof ThreadSteps thread) {
      return all(thread.steps()).map(items -> new Call("thread(", items, ")"));
    }
    if (value instanceof FirstSteps first) {
      return all(first.steps()).map(items -> new Call("first(", items, ")"));
    }
    if (value instanceof Step step) {
      return spelledStep(step);
    }
    if (value instanceof Handle handle) {
      return Optional.of(
          new Text("handle(" + quoted(handle.name()) + ", " + handle.number() + ")"));
    }
    // as its domain said to write it (decision 95)
    var form = written.get(value);
    return form != null ? writtenAs(form) : spelledValue(value);
  }

  /** A value but a step as source: a collection, an optional, a record or a scalar. */
  private Optional<Node> spelledValue(Object value) {
    if (value instanceof List<?> list) {
      return collection("List.of(", list);
    }
    if (value instanceof Set<?> set) {
      return collection("Set.of(", set);
    }
    if (value instanceof Map<?, ?> map) {
      return mapSource(map);
    }
    if (value instanceof Optional<?> optional) {
      return optional.isEmpty()
          ? Optional.of(new Text("Optional.empty()"))
          : spelled(optional.get()).map(inner -> new Call("Optional.of(", List.of(inner), ")"));
    }
    if (value instanceof Record record) {
      return all(components(record))
          .map(items -> new Call("new " + constructor(record) + "(", items, ")"));
    }
    if (value.getClass().isArray()) {
      return Scalars.arraySource(value).<Node>map(Text::new).or(() -> referenceArray(value));
    }
    return scalar(value).map(Text::new);
  }

  /**
   * {@code new String[] {null, "a"}}: an array of objects, each element as source, a null and a
   * nested array included; none if an element, or the type, has no source form.
   */
  private Optional<Node> referenceArray(Object array) {
    return arrayType(array.getClass())
        .flatMap(type -> all(Scalars.elements(array)).map(items -> arrayOf(type, items)));
  }

  private static Node arrayOf(String type, List<Node> items) {
    return new Call("new " + type + " {", items, "}");
  }

  /** {@code String[][]}, as source names an array type; none for a type with no name. */
  private Optional<String> arrayType(Class<?> type) {
    if (type.isArray()) {
      return arrayType(type.getComponentType()).map(component -> component + "[]");
    }
    return type.isAnonymousClass() || type.isHidden() ? Optional.empty() : Optional.of(name(type));
  }

  /**
   * {@code List.of(…)} or {@code Set.of(…)}, {@code open}; none if it holds a null, as they throw.
   */
  private Optional<Node> collection(String open, Collection<?> items) {
    return holdsNull(items) ? Optional.empty() : all(items).map(said -> new Call(open, said, ")"));
  }

  /** The text {@code form} gives, or none if it throws or gives none. */
  private static Optional<Node> writtenAs(Supplier<String> form) {
    try {
      return Optional.ofNullable(form.get()).map(Text::new);
    } catch (RuntimeException e) {
      return Optional.empty();
    }
  }

  /**
   * {@code step("withdraw", "alice", 1L)}: a step as {@code .example(…)} pins it; or, when a step
   * builder generated it, {@code withdraw("alice", 1L)}, as the trace reads. A handle is its step
   * builder's reference, {@code account(1)}, else {@code handle("account", 1)}. What it keeps isn't
   * pinned: it keeps it again as it's replayed.
   */
  private Optional<Node> spelledStep(Step step) {
    var arguments = new ArrayList<Node>();
    for (var argument : step.arguments()) {
      var said =
          argument instanceof Handle handle && step.referenced(handle)
              ? Optional.<Node>of(new Text(handle.name() + "(" + handle.number() + ")"))
              : spelled(argument);
      if (said.isEmpty()) {
        return Optional.empty();
      }
      arguments.add(said.get());
    }
    if (step.typed()) {
      return Optional.of(new Call(step.name() + "(", arguments, ")"));
    }
    var named = new ArrayList<Node>();
    named.add(new Text(quoted(step.name())));
    named.addAll(arguments);
    return Optional.of(new Call("step(", named, ")"));
  }

  /** {@code Map.of(k1, v1, …)}, or {@code Map.ofEntries(…)} past the ten pairs Map.of takes. */
  private Optional<Node> mapSource(Map<?, ?> map) {
    var flat = new ArrayList<@Nullable Object>();
    map.forEach((key, entryValue) -> {
      flat.add(key);
      flat.add(entryValue);
    });
    if (holdsNull(flat)) {
      return Optional.empty(); // as Map.of and Map.entry throw on a null
    }
    return all(flat)
        .map(items -> map.size() <= 10 ? new Call("Map.of(", items, ")") : entries(items));
  }

  private Optional<String> scalar(Object value) {
    if (value == null) {
      return Optional.of("null");
    }
    if (value instanceof String text) {
      return Optional.of(quoted(text));
    }
    if (value instanceof Boolean) {
      return Optional.of(value.toString());
    }
    if (value instanceof Enum<?> constant) {
      return Optional.of(name(constant.getDeclaringClass()) + "." + constant.name());
    }
    return number(value).or(() -> Scalars.source(value)).or(() -> TimeSource.of(value));
  }

  private static Optional<String> number(Object value) {
    if (value instanceof Integer number) {
      return Optional.of(WholeNumbers.source(number, WholeNumbers.Width.INT));
    }
    if (value instanceof Long number) {
      return Optional.of(WholeNumbers.source(number, WholeNumbers.Width.LONG));
    }
    if (value instanceof Double number) {
      return Optional.of(doubleLiteral(number));
    }
    return Optional.empty();
  }

  private static String doubleLiteral(Double number) {
    if (number.isNaN()) {
      return "Double.NaN";
    }
    if (number.isInfinite()) {
      return number > 0 ? "Double.POSITIVE_INFINITY" : "Double.NEGATIVE_INFINITY";
    }
    return ShortestDecimal.of(number);
  }

  /** Whether {@code values} holds a null, asked of each, since {@code List.of}'s throws. */
  private static boolean holdsNull(Collection<?> values) {
    return values.stream().anyMatch(Objects::isNull);
  }

  private Optional<List<Node>> all(Collection<?> values) {
    var out = new ArrayList<Node>();
    for (var value : values) {
      var said = spelled(value);
      if (said.isEmpty()) {
        return Optional.empty();
      }
      out.add(said.get());
    }
    return Optional.of(out);
  }

  private static Node entries(List<Node> items) {
    var entries = new ArrayList<Node>();
    for (int i = 0; i < items.size(); i += 2) {
      entries.add(new Call("Map.entry(", List.of(items.get(i), items.get(i + 1)), ")"));
    }
    return new Call("Map.ofEntries(", entries, ")");
  }

  /**
   * Each record type in {@code values}, at any depth, with its components' names, in the order they
   * first appear: {@code Order(held, quantity, limit)}. A counterexample's {@code new Order(0, 1,
   * 1)} stays source to paste, and this, as a comment after it, says which number is which. Empty
   * when no value is or holds a record: a number, a string or a list of them says what it is.
   */
  public Optional<String> recordShapes(Object[] values) {
    var types = new java.util.LinkedHashSet<Class<?>>();
    for (var value : values) {
      collectRecords(value, types);
    }
    return types.isEmpty()
        ? Optional.empty()
        : Optional.of(types.stream().map(this::shape).collect(Collectors.joining(", ")));
  }

  private String shape(Class<?> type) {
    return Arrays.stream(type.getRecordComponents())
        .map(RecordComponent::getName)
        .collect(Collectors.joining(", ", name(type) + "(", ")"));
  }

  private static void collectRecords(@Nullable Object value, Set<Class<?>> types) {
    if (value instanceof Handle) {
      return; // printed by its name, account1, not as a record
    }
    if (value instanceof Record record && opened(record)) {
      types.add(record.getClass());
      components(record).forEach(component -> collectRecords(component, types));
    } else if (value instanceof Collection<?> items) {
      items.forEach(item -> collectRecords(item, types));
    } else if (value instanceof Map<?, ?> map) {
      map.forEach((key, entry) -> {
        collectRecords(key, types);
        collectRecords(entry, types);
      });
    } else if (value instanceof Optional<?> optional) {
      optional.ifPresent(inner -> collectRecords(inner, types));
    }
  }

  private String constructor(Record record) {
    var type = record.getClass();
    return name(type) + (type.getTypeParameters().length > 0 ? "<>" : "");
  }

  /**
   * A type as source names it: from its top-level class, {@code Trade.Side}, unless that is the
   * test's own, whose nested types the test names from inside it. A local type has its simple name.
   */
  private String name(Class<?> type) {
    var outer = type.getDeclaringClass();
    if (outer == null || outer == home) {
      return type.getSimpleName();
    }
    return name(outer) + "." + type.getSimpleName();
  }

  private static Class<?> topLevel(Class<?> type) {
    var outer = type.getDeclaringClass();
    return outer == null ? type : topLevel(outer);
  }

  /**
   * Whether {@code record}'s components can be read: not when a test's module doesn't open its
   * package to proptastic, and then it's shown by its {@code toString}.
   */
  private static boolean opened(Record record) {
    return Arrays.stream(record.getClass().getRecordComponents())
        .allMatch(component -> component.getAccessor().trySetAccessible());
  }

  private static List<@Nullable Object> components(Record record) {
    return Arrays.stream(record.getClass().getRecordComponents())
        .<@Nullable Object>map(component -> read(component, record))
        .toList();
  }

  private static @Nullable Object read(RecordComponent component, Record record) {
    try {
      var accessor = component.getAccessor();
      accessor.trySetAccessible();
      return accessor.invoke(record);
    } catch (ReflectiveOperationException e) {
      return new Object(); // which has no source form
    }
  }

  /**
   * {@code text} as a Java string literal: quotes, backslashes and controls escaped, and the
   * invisible ones too (format characters such as U+202E, separators, lone surrogates), so a drawn
   * string can't reorder or hide what a person or an agent reads.
   */
  public static String quoted(String text) {
    var out = new StringBuilder("\"");
    text.codePoints().forEach(point -> append(out, point));
    return out.append('"').toString();
  }

  /**
   * {@code text} with what can't be seen escaped, as {@link #quoted} escapes it, but neither quoted
   * nor its quotes and backslashes escaped: a value's own words, such as a state's {@code
   * toString}, as it would print them.
   */
  public static String visible(String text) {
    var out = new StringBuilder();
    text.codePoints()
        .forEach(point -> {
          if (point == '"' || point == '\\') {
            out.appendCodePoint(point);
          } else {
            append(out, point);
          }
        });
    return out.toString();
  }

  private static void append(StringBuilder out, int point) {
    switch (point) {
      case '"' -> out.append("\\\"");
      case '\\' -> out.append("\\\\");
      case '\n' -> out.append("\\n");
      case '\t' -> out.append("\\t");
      case '\r' -> out.append("\\r");
      default -> {
        if (invisible(point)) {
          // as escapes, which a reader can see and javac can read
          for (char unit : Character.toChars(point)) {
            out.append(Plain.format("\\u%04x", (int) unit));
          }
        } else {
          out.appendCodePoint(point);
        }
      }
    }
  }

  /**
   * A control, format or separator character, a lone surrogate, private use, or one Unicode hasn't
   * defined, as Unicode 16.0.0 says, whatever the JDK (decision 101).
   */
  private static boolean invisible(int point) {
    return Escaped.escaped(point);
  }
}
