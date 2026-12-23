package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A whole number at or near its type's bound, or within one of a power of two, as a failure shows
/// it (decision 188): each of the rule's cases, and every pin line compiled back to the value.
class WholeNumbersTest {
  @TempDir Path dir;

  /// `number` as the counterexample line shows it, then as the pin line writes it.
  private static void reads(Object number, String shown, String source) {
    assertEquals(shown, Show.of(number), () -> "shown: " + number);
    assertEquals(Optional.of(source), Show.source(number), () -> "source: " + number);
  }

  @Test
  void aBoundIsNamed() {
    reads(Integer.MAX_VALUE, "Integer.MAX_VALUE", "Integer.MAX_VALUE");
    reads(Integer.MIN_VALUE, "Integer.MIN_VALUE", "Integer.MIN_VALUE");
    reads(Long.MAX_VALUE, "Long.MAX_VALUE", "Long.MAX_VALUE");
    reads(Long.MIN_VALUE, "Long.MIN_VALUE", "Long.MIN_VALUE");
  }

  @Test
  void aNumberNearABoundIsNamedByIt() {
    reads(Integer.MAX_VALUE - 1, "Integer.MAX_VALUE - 1", "Integer.MAX_VALUE - 1");
    reads(Integer.MIN_VALUE + 99, "Integer.MIN_VALUE + 99", "Integer.MIN_VALUE + 99");
    reads(Long.MAX_VALUE - 99, "Long.MAX_VALUE - 99", "Long.MAX_VALUE - 99");
    reads(Long.MIN_VALUE + 2, "Long.MIN_VALUE + 2", "Long.MIN_VALUE + 2");
    // a hundred away, it's a number like any other
    reads(Integer.MAX_VALUE - 100, "2147483547", "2147483547");
    reads(Long.MIN_VALUE + 100, "-9223372036854775708", "-9223372036854775708L");
    // a long's bound is a long's: an int's in a long is near a power of two
    reads((long) Integer.MAX_VALUE - 1, "2147483646", "2147483646L");
  }

  @Test
  void everyNumberIsInDecimalWhenAsked() {
    System.setProperty(Setting.NUMBERS.property(), "decimal");
    try {
      reads(Integer.MAX_VALUE, "2147483647", "2147483647");
      reads(Integer.MIN_VALUE, "-2147483648", "-2147483648");
      reads(Long.MAX_VALUE - 1, "9223372036854775806", "9223372036854775806L");
      reads(Long.MIN_VALUE, "-9223372036854775808", "-9223372036854775808L");
      reads(4_294_967_295L, "4294967295", "4294967295L");
      reads(-2_147_483_649L, "-2147483649", "-2147483649L");
      reads(50L, "50", "50L");
    } finally {
      System.clearProperty(Setting.NUMBERS.property());
    }
  }

  @Test
  void aNumberWithinOneOfAPowerOfTwoIsInHex() {
    reads(4_294_967_295L, "0xFFFF_FFFF", "0xFFFF_FFFFL");
    reads(4_294_967_296L, "0x1_0000_0000", "0x1_0000_0000L");
    reads((long) Integer.MAX_VALUE, "0x7FFF_FFFF", "0x7FFF_FFFFL");
    reads(2_147_483_648L, "0x8000_0000", "0x8000_0000L");
    reads(-2_147_483_649L, "-0x8000_0001", "-0x8000_0001L");
    reads(1L << 62, "0x4000_0000_0000_0000", "0x4000_0000_0000_0000L");
    reads(9_007_199_254_740_993L, "0x20_0000_0000_0001", "0x20_0000_0000_0001L");
    reads(131_071, "0x1_FFFF", "0x1_FFFF");
    reads(-(1 << 30), "-0x4000_0000", "-0x4000_0000");
  }

  @Test
  void anyOtherNumberIsDecimal() {
    // five digits or fewer, a short's and a char's whole range, whatever it is
    reads(65_535, "65535", "65535");
    reads(65_536L, "65536", "65536L");
    reads(99_999, "99999", "99999");
    reads(-32_768, "-32768", "-32768");
    reads((short) 32_767, "32767", "(short) 32767");
    reads((byte) -128, "-128", "(byte) -128");
    // two from a power of two, or just short of the least
    reads(131_070, "131070", "131070");
    reads(131_074, "131074", "131074");
    reads(4_294_967_294L, "4294967294", "4294967294L");
    reads(123_456_789L, "123456789", "123456789L");
  }

  @Test
  void anEventReadsTheNumberAsItIs() {
    var raw = Show.anywhere().raw();
    assertEquals(
        "[2147483647, 4294967295, -9223372036854775808]",
        raw.value(List.of(Integer.MAX_VALUE, 4_294_967_295L, Long.MIN_VALUE)));
    assertEquals(
        "[2147483647]",
        raw.writing(new java.util.IdentityHashMap<>()).value(List.of(Integer.MAX_VALUE)));
  }

  @Test
  void aValueInsideAnotherIsNamedToo() {
    assertEquals(
        "[Long.MAX_VALUE, 0xFFFF_FFFF, 7]", Show.of(List.of(Long.MAX_VALUE, 4_294_967_295L, 7L)));
    assertEquals(
        Optional.of("new long[] {Long.MAX_VALUE - 1, 0x1_0000_0000L}"),
        Show.source(new long[] {Long.MAX_VALUE - 1, 4_294_967_296L}));
  }

  /// Every number the rule names, a hundred and one each side of each bound and two each side of
  /// each power of two, as `int`s and `long`s, then decimal ones.
  private static List<Object[]> cases() {
    var cases = new ArrayList<Object[]>();
    for (long distance = 0; distance <= 101; distance++) {
      cases.add(
          new Object[] {Integer.MAX_VALUE - (int) distance, Integer.MIN_VALUE + (int) distance});
      cases.add(new Object[] {Long.MAX_VALUE - distance, Long.MIN_VALUE + distance});
    }
    for (int power = 16; power <= 62; power++) {
      for (long offset = -2; offset <= 2; offset++) {
        long number = (1L << power) + offset;
        cases.add(new Object[] {number, -number});
        if (power < 31) {
          cases.add(new Object[] {(int) number, (int) -number});
        }
      }
    }
    cases.add(
        new Object[] {List.of(Long.MAX_VALUE, 4_294_967_295L), new int[] {Integer.MIN_VALUE}});
    cases.add(new Object[] {99_999, 100_000L, -123_456_789});
    return cases;
  }

  @Test
  void everyPinCompilesToTheValueThatFailed() throws Exception {
    var cases = cases();
    var pins = new ArrayList<String>();
    for (var values : cases) {
      pins.add(Show.anywhere().example(values, 100).orElseThrow());
    }
    var pasted = pasted(pins);
    for (int i = 0; i < cases.size(); i++) {
      assertArrayEquals(cases.get(i), pasted.get(i), pins.get(i));
    }
  }

  /// What each of `pins` makes, pasted after a receiver whose `example` keeps its values, compiled
  /// and run: an `int` stays an `Integer`, a `long` a `Long`.
  @SuppressWarnings("unchecked") // the class compiled here is a Supplier of exactly that
  private List<Object[]> pasted(List<String> pins) throws Exception {
    var source = new StringBuilder("import java.util.*;\n");
    source.append("public class Pasted implements java.util.function.Supplier<List<Object[]>> {\n");
    source.append(
        "  static final class Pins {\n    final List<Object[]> kept = new ArrayList<>();\n");
    source.append("    Pins example(Object... values) { kept.add(values); return this; }\n  }\n");
    source.append("  public List<Object[]> get() {\n    var pins = new Pins();\n");
    for (var pin : pins) {
      source.append("    pins").append(pin).append(";\n");
    }
    source.append("    return pins.kept;\n  }\n}\n");
    var file = Files.writeString(dir.resolve("Pasted.java"), source);
    var errors = new ByteArrayOutputStream();
    int status =
        ToolProvider.getSystemJavaCompiler()
            .run(null, null, errors, "-d", dir.toString(), file.toString());
    assertEquals(0, status, () -> source + errors.toString(StandardCharsets.UTF_8));
    try (var loader = new URLClassLoader(new java.net.URL[] {dir.toUri().toURL()}, null)) {
      var pasted = loader.loadClass("Pasted").getConstructor().newInstance();
      return ((Supplier<List<Object[]>>) pasted).get();
    }
  }
}
