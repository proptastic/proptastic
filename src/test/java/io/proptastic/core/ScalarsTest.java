package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/** An array as Java source writes it, which only an array of a primitive type has here. */
class ScalarsTest {
  @Test
  void anArrayOfAPrimitiveIsWrittenAsItsInitializer() {
    assertEquals(Optional.of("new int[] {1, -1}"), Scalars.arraySource(new int[] {1, -1}));
  }

  @Test
  void anArrayOfObjectsIsLeftToTheCallerToWrite() {
    assertEquals(Optional.empty(), Scalars.arraySource(new String[] {"a"}));
  }
}
