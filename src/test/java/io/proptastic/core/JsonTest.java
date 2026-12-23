package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** A value as JSON reads it, where a null stays a null. */
class JsonTest {
  @Test
  void aNullIsNullAloneAndInAList() {
    assertNull(Json.plain(null));
    assertEquals(Arrays.asList(1L, null), Json.plain(Arrays.asList(1, null)));
  }
}
