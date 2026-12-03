package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/how-values-are-drawn.mdx: every value of a small domain, once each. */
class ExhaustivelyTest {
  enum Side {
    BUY,
    SELL
  }

  /** The fee in cents: 1 per lot, waived for an urgent buy of up to 2 lots. */
  static int fee(Side side, int lots, boolean urgent) {
    return side == Side.BUY && urgent && lots < 2 ? 0 : lots;
  }

  // snippet: exhaustively-fee
  @Test
  void aFeeIsNeverMoreThanALotEach() {
    forAll(any(Side.class), integers().atLeast(1).atMost(10), booleans())
        .exhaustively()
        .check((side, lots, rush) -> assertTrue(fee(side, lots, rush) <= lots));
  }

  // end snippet

  @Tag("failing")
  // snippet: exhaustively-waived
  @Test
  void anUrgentBuyOfUpToTwoLotsIsFree() {
    forAll(integers().atLeast(1).atMost(10))
        .exhaustively()
        .check(lots -> assertTrue(lots > 2 || fee(Side.BUY, lots, true) == 0));
  }

  // end snippet

  // snippet: exhaustively-hint
  @Test
  void aFeeIsNeverMoreThanALot() {
    forAll(integers().atLeast(1).atMost(10), booleans())
        .check((lots, rush) -> assertTrue(fee(Side.SELL, lots, rush) <= lots));
  }

  // end snippet

  @Tag("failing")
  // snippet: exhaustively-too-many
  @Test
  void aFeeIsNeverMoreThanALotForAnyCount() {
    forAll(integers().atLeast(1), booleans())
        .exhaustively()
        .check((lots, rush) -> assertTrue(fee(Side.SELL, lots, rush) <= lots));
  }
  // end snippet
}
