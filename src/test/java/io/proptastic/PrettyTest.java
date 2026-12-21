package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Show;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A counterexample too wide for one line, in the stacked form: nested records, lists and enums
 * break over lines as Java source, and the pin line still compiles. Golden: each test holds the
 * whole block as a person reads it.
 */
class PrettyTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.REDRAWS);
  }

  private static final String THREE_LINES =
      """
      aNestedRecordBreaksOverLines failed after 4 tries (seed 0x1)
        shrunk counterexample:
          order = new Orders.Order(
              "",
              [
                  new Orders.Line("", 0, Orders.Status.OPEN),
                  new Orders.Line("", 0, Orders.Status.OPEN),
                  new Orders.Line("", 0, Orders.Status.OPEN)],
              Optional.empty())
          // Orders.Order(customer, lines, gift), Orders.Line(sku, quantity, status)
        pin it:
          .example(
              new Orders.Order(
                  "",
                  List.of(
                      new Orders.Line("", 0, Orders.Status.OPEN),
                      new Orders.Line("", 0, Orders.Status.OPEN),
                      new Orders.Line("", 0, Orders.Status.OPEN)),
                  Optional.empty()))\
      """;

  @Test
  void aNestedRecordBreaksOverLines() throws Exception {
    // every part shown, as with the explain phase off, so the record is too wide for a line
    System.setProperty(Settings.REDRAWS, "0");
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(any(Orders.Order.class))
                    .seed(1)
                    .check(order -> assertTrue(order.lines().size() < 3)));
    var report = failed.report().lines().filter(line -> !line.contains("rerun")).toList();
    assertEquals(THREE_LINES, String.join("\n", report.subList(0, 19)));
    assertCompiles(String.join("\n", report.subList(12, 19)));
  }

  @Test
  void eachDrawGetsALineOfItsOwnWhenOneBreaks() throws Exception {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(
                        lists(any(Orders.Line.class)),
                        maps(strings(), elements(Orders.Status.values())))
                    .seed(3)
                    .check((lines, statuses) -> assertTrue(lines.size() < 4)));
    var report = failed.report();
    var pin = report.substring(report.indexOf("    .example("));
    pin = pin.contains("\n  rerun:") ? pin.substring(0, pin.indexOf("\n  rerun:")) : pin;
    assertTrue(report.contains("\n    lines = [\n        new Orders.Line("), report);
    assertTrue(report.contains("],\n    statuses = {"), report);
    assertCompiles(pin);
  }

  @Test
  void aValueBreaksOnlyWhereItHelps() {
    var here = Show.in(PrettyTest.class);
    // within the width, flat
    assertEquals("[1, 2]", here.value(List.of(1, 2), 0, 10));
    // one literal alone can't be shortened by breaking
    assertEquals(
        ".example(\"" + "a".repeat(20) + "\")",
        here.example(new Object[] {"a".repeat(20)}, 10).orElseThrow());
    assertEquals(
        "{\n    \"a\"=[\n        Orders.Status.OPEN,\n        Orders.Status.SHIPPED]}",
        here.value(Map.of("a", List.of(Orders.Status.OPEN, Orders.Status.SHIPPED)), 0, 20));
    assertEquals(
        ".example(\n    Optional.of(\n        List.of(1, 2)))",
        here.example(new Object[] {Optional.of(List.of(1, 2))}, 22).orElseThrow());
  }

  @Test
  void pinsOfDatesTimesAndEveryPrimitiveCompile() throws Exception {
    var values =
        new Object[] {
          java.time.LocalDate.of(2000, 2, 29),
          java.time.LocalTime.of(0, 0, 0, 1),
          java.time.LocalDateTime.of(2001, 1, 1, 9, 30),
          java.time.Instant.parse("2038-01-19T03:14:08Z"),
          java.time.Duration.ofHours(-25),
          java.time.ZoneOffset.of("+05:45"),
          java.time.ZonedDateTime.of(
              java.time.LocalDateTime.of(2026, 3, 29, 2, 30), java.time.ZoneId.of("Europe/London")),
          (byte) -1,
          (short) 7,
          '\'',
          '\u202e',
          1.5f,
          Float.NaN,
          java.math.BigInteger.TWO.pow(70),
          new byte[] {1, -1},
          new char[] {'a', '"'},
          new int[] {Integer.MIN_VALUE}
        };
    var pin = Show.in(PrettyTest.class).example(values, 1_000).orElseThrow();
    assertCompiles(pin);
  }

  /** Compiles a pin line, as pasted into a test in this package, against the test classes. */
  private void assertCompiles(String pinLine) throws Exception {
    var args = pinLine.strip().replaceFirst("^\\.example\\(", "").replaceFirst("\\)$", "");
    var source =
        "package io.proptastic;\nimport java.util.*;\nimport java.time.*;\nimport java.math.*;\nclass Pasted {\n  List<Object> pinned = List.of(\n"
            + args
            + ");\n}\n";
    var file = Files.writeString(dir.resolve("Pasted.java"), source);
    var errors = new ByteArrayOutputStream();
    int status =
        ToolProvider.getSystemJavaCompiler()
            .run(
                null,
                null,
                errors,
                "-d",
                dir.toString(),
                "-cp",
                System.getProperty("java.class.path"),
                file.toString());
    assertEquals(0, status, () -> source + errors.toString(StandardCharsets.UTF_8));
  }
}
