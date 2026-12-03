package io.proptastic;

import static java.util.Map.entry;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The domain {@code any(T.class)} draws each scalar type from (decision 84): primitives and their
 * boxes, strings, {@code BigInteger}, and {@code java.time}'s types, each from its own word, so a
 * record's component draws what the word would.
 */
final class Scalars {
  private Scalars() {}

  static final Map<Class<?>, Supplier<Domain<?>>> BY_TYPE =
      Map.ofEntries(
          entry(int.class, Proptastic::integers),
          entry(Integer.class, Proptastic::integers),
          entry(long.class, Proptastic::longs),
          entry(Long.class, Proptastic::longs),
          entry(double.class, Proptastic::doubles),
          entry(Double.class, Proptastic::doubles),
          entry(boolean.class, Proptastic::booleans),
          entry(Boolean.class, Proptastic::booleans),
          entry(String.class, Proptastic::strings),
          entry(byte.class, Scalars::bytes),
          entry(Byte.class, Scalars::bytes),
          entry(short.class, Scalars::shorts),
          entry(Short.class, Scalars::shorts),
          entry(char.class, Scalars::characters),
          entry(Character.class, Scalars::characters),
          entry(float.class, Scalars::floats),
          entry(Float.class, Scalars::floats),
          entry(BigInteger.class, Scalars::bigIntegers),
          entry(LocalDate.class, Proptastic::dates),
          entry(LocalTime.class, Proptastic::times),
          entry(LocalDateTime.class, Proptastic::dateTimes),
          entry(Instant.class, Proptastic::instants),
          entry(Duration.class, Proptastic::durations),
          entry(ZoneOffset.class, Proptastic::offsets),
          entry(BigDecimal.class, Proptastic::decimals),
          entry(UUID.class, Proptastic::uuids));

  /** A {@code byte}, an integer within its bounds: 0 the simplest, both ends drawn often. */
  private static Domain<Byte> bytes() {
    return Proptastic.integers()
        .atLeast(Byte.MIN_VALUE)
        .atMost(Byte.MAX_VALUE)
        .map(number -> (byte) (int) number);
  }

  /** A {@code short}, an integer within its bounds: 0 the simplest, both ends drawn often. */
  private static Domain<Short> shorts() {
    return Proptastic.integers()
        .atLeast(Short.MIN_VALUE)
        .atMost(Short.MAX_VALUE)
        .map(number -> (short) (int) number);
  }

  /**
   * A {@code char}: a character of the Basic Multilingual Plane in strings' order, never a lone
   * surrogate.
   */
  private static Domain<Character> characters() {
    return Domain.of("characters", source -> (char) StringDomain.bmpCodePoint(source));
  }

  /**
   * A {@code float}: a {@code double} as the nearest {@code float}, {@code NaN} and infinities
   * kept.
   */
  private static Domain<Float> floats() {
    return Proptastic.doubles().map(number -> (float) (double) number);
  }

  /** A {@code BigInteger} within a {@code long}'s range, until wide choices draw past it. */
  private static Domain<BigInteger> bigIntegers() {
    return Proptastic.longs().map(BigInteger::valueOf);
  }

  /** An array of a primitive type: a list of its elements, as an array. */
  static Domain<?> array(Class<?> type, Domain<?> elements) {
    return Proptastic.lists(elements).map(list -> filled(type.getComponentType(), list));
  }

  private static Object filled(Class<?> component, List<?> items) {
    var array = Array.newInstance(component, items.size());
    for (int at = 0; at < items.size(); at++) {
      Array.set(array, at, items.get(at));
    }
    return array;
  }
}
