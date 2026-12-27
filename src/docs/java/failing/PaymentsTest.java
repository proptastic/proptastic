package failing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/when-a-write-fails.mdx: a payment that went through, and reported that it hadn't. */
class PaymentsTest {
  /** How many times a payment is tried. */
  private static final int TRIES = 3;

  // snippet: failing-pay-again
  /** Pays the order, trying again when the call fails. */
  static void pay(Bank bank, String order, long cents) throws IOException {
    for (int tries = 1; ; tries++) {
      try {
        bank.charge(order + "/" + tries, cents);
        return;
      } catch (IOException timedOut) {
        if (tries == TRIES) {
          throw timedOut;
        }
      }
    }
  }

  // end snippet

  // snippet: failing-fake-bank
  /** A bank whose first calls fail, before the charge or after it. */
  static final class Bank {
    private final Map<String, Long> charges = new TreeMap<>();
    private final int fails;
    private final boolean charged;

    Bank(int fails, boolean charged) {
      this.fails = fails;
      this.charged = charged;
    }

    private int calls;

    /** Charges once for each key, however often it's asked. */
    void charge(String key, long cents) throws IOException {
      boolean failing = calls++ < fails;
      if (!failing || charged) {
        charges.put(key, cents);
      }
      if (failing) {
        throw new IOException("timed out");
      }
    }

    long total() {
      return charges.values().stream().mapToLong(cents -> cents).sum();
    }
  }

  // end snippet

  @Tag("failing")
  // snippet: failing-charged-once
  @Test
  void anOrderIsChargedOnce() {
    var prices = longs().atLeast(1).atMost(100_000);
    var calls = integers().atLeast(0).atMost(2);
    forAll(prices, calls, booleans())
        .check((cents, fails, charged) -> {
          var bank = new Bank(fails, charged);
          pay(bank, "order-1", cents);
          assertEquals(cents, bank.total());
        });
  }

  // end snippet

  // snippet: failing-pay-once
  /** Pays the order under one key, so the bank knows a retry. */
  static void payOnce(Bank bank, String order, long cents) throws IOException {
    for (int tries = 1; ; tries++) {
      try {
        bank.charge(order, cents);
        return;
      } catch (IOException timedOut) {
        if (tries == TRIES) {
          throw timedOut;
        }
      }
    }
  }

  // end snippet

  @Test
  void anOrderPaidUnderOneKeyIsChargedOnce() {
    var prices = longs().atLeast(1).atMost(100_000);
    var calls = integers().atLeast(0).atMost(2);
    forAll(prices, calls, booleans())
        .check((cents, fails, charged) -> {
          var bank = new Bank(fails, charged);
          payOnce(bank, "order-1", cents);
          assertEquals(cents, bank.total());
        });
  }
}
