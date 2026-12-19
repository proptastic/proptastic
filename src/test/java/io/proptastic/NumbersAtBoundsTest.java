package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Events;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A counterexample at a whole number's bound names it, and one within one of a power of two is in
/// hex, on the counterexample line and the pin line alike, where an event keeps the number as it is
/// (decision 188). Golden: each test holds the whole report.
class NumbersAtBoundsTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    for (var key : List.of(Settings.REPLAY, Settings.DIR, Events.SETTING)) {
      System.clearProperty(key);
    }
  }

  private static void oneMoreIsMore() {
    forAll(integers()).seed(0x5eed).check(count -> assertTrue(count + 1 > count));
  }

  @Test
  void aCounterexampleAtABoundIsNamedByIt() {
    var failed = assertThrows(PropertyFailure.class, NumbersAtBoundsTest::oneMoreIsMore);
    assertEquals(
        """
        aCounterexampleAtABoundIsNamedByIt failed after 15 tries (seed 0x5eed)
          shrunk counterexample: count = Integer.MAX_VALUE
                         pin it: .example(Integer.MAX_VALUE)\
        """,
        failed.report());
    // mutastic reads the line after the header as the input, the name and all
    assertEquals(
        "  shrunk counterexample: count = Integer.MAX_VALUE",
        failed.report().lines().toList().get(1));
  }

  @Test
  void aCounterexampleNextToAPowerOfTwoIsInHex() {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(longs())
                    .seed(0x5eed)
                    .check(millis -> assertEquals(millis, (long) Math.toIntExact(millis))));
    // the least long an int can't hold: the high bit of 32
    assertEquals(
        """
        aCounterexampleNextToAPowerOfTwoIsInHex failed after 2 tries (seed 0x5eed)
          shrunk counterexample: millis = 0x8000_0000
                         pin it: .example(0x8000_0000L)\
        """,
        failed.report());
  }

  @Test
  void anEventKeepsTheNumberAsItIs() throws Exception {
    System.setProperty(Events.SETTING, "true");
    assertThrows(PropertyFailure.class, NumbersAtBoundsTest::oneMoreIsMore);
    var event =
        Files.readString(
            Events.file(
                dir, NumbersAtBoundsTest.class.getName() + "#anEventKeepsTheNumberAsItIs()"));
    assertTrue(
        event.contains(
            "\"counterexample\":{\"text\":\"count = Integer.MAX_VALUE\","
                + "\"values\":[{\"name\":\"count\",\"text\":\"2147483647\"}]}"),
        event);
    assertTrue(event.contains("\"pin\":\".example(Integer.MAX_VALUE)\""), event);
  }
}
