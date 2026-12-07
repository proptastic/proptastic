package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CharactersTest {
  @Test
  void aCharacterPastTheEverydayOnesIsUnusualUnderEitherBound() {
    long[] bounds = {Characters.BOUND, Characters.BOUND_WITH_SURROGATES, 1_000, Characters.BOUND};
    long[] values = {Characters.EVERYDAY, Characters.EVERYDAY, 500, Characters.EVERYDAY - 1};
    assertTrue(Characters.unusual(values, bounds, 0));
    assertTrue(Characters.unusual(values, bounds, 1), "a lone surrogate's bound too");
    assertFalse(Characters.unusual(values, bounds, 2), "a number, not a character");
    assertFalse(Characters.unusual(values, bounds, 3), "the last everyday one, ~");
    assertEquals(2, Characters.unusual(values, bounds));
  }
}
