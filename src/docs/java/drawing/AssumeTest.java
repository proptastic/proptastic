package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/domains.mdx: assume, which skips a try that the check doesn't apply to. */
class AssumeTest {
  /** {@code value}, moved into {@code low} to {@code high}. */
  static int clamp(int value, int low, int high) {
    return Math.max(low, Math.min(high, value));
  }

  // snippet: assume-a-range
  @Test
  void clampingKeepsAValueInItsRange() {
    forAll(integers(), integers(), integers())
        .check(
            (value, low, high) -> {
              assume(low <= high);
              int clamped = clamp(value, low, high);
              assertTrue(low <= clamped && clamped <= high);
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: assume-too-much
  @Test
  void clampingIntoOneValueGivesThatValue() {
    forAll(integers(), integers(), integers())
        .check(
            (value, low, high) -> {
              assume(low.equals(high));
              assertEquals(low, clamp(value, low, high));
            });
  }

  // end snippet

  // snippet: assume-junit
  @Test
  void clampingKeepsAValueInItsRangeWithJUnit() {
    forAll(integers(), integers(), integers())
        .check(
            (value, low, high) -> {
              assumeTrue(low <= high);
              int clamped = clamp(value, low, high);
              assertTrue(low <= clamped && clamped <= high);
            });
  }
  // end snippet
}
