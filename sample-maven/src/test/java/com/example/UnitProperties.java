package com.example;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * A unit test Surefire runs, which fails when {@code SAMPLE_UNIT_FAILS} is set: {@code just maven}
 * sets it to show that Failsafe's rerun line runs its property without running this first.
 */
class UnitProperties {
  @Test
  void failsWhenAsked() {
    assertNull(System.getenv("SAMPLE_UNIT_FAILS"), "SAMPLE_UNIT_FAILS is set: failing on purpose");
  }
}
