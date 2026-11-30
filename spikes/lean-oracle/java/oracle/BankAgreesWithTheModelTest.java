package oracle;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Java bank against the Lean model: whatever the accounts and the transfer, they agree. */
class BankAgreesWithTheModelTest {
  private static LeanModel model;

  @BeforeAll
  static void startTheModel() {
    long start = System.nanoTime();
    model = LeanModel.start(Path.of(System.getProperty("lean.oracle", "bank-oracle")));
    model.transfer(Map.of(), "alice", "bob", 0); // waits for the process to answer once
    System.err.printf("the Lean model started in %d ms%n", (System.nanoTime() - start) / 1_000_000);
  }

  @AfterAll
  static void stopTheModel() {
    System.err.println(model.timings());
    model.close();
  }

  @Test
  void theBankAgreesWithTheModel() {
    agreesWithTheModel(Bank::new);
  }

  @Tag("failing")
  @Test
  void theBankThatPaysItselfAgreesWithTheModel() {
    agreesWithTheModel(BankThatPaysItself::new);
  }

  static void agreesWithTheModel(Supplier<Ledger> banks) {
    forAll(accounts(), people(), people(), amounts())
        .check(
            (accounts, from, to, amount) -> {
              var bank = banks.get();
              accounts.forEach(bank::open);

              bank.transfer(from, to, amount);
              var theModelSays = model.transfer(accounts, from, to, amount);

              assertEquals(theModelSays, new TreeMap<>(bank.balances()));
            });
  }

  /** Up to three accounts, so some transfers name someone with no account. */
  static Domain<Map<String, Long>> accounts() {
    return maps(people(), balances()).ofSize(atMost(3));
  }

  static Domain<String> people() {
    return elements("alice", "bob", "carol");
  }

  static Domain<Long> balances() {
    return longs().atLeast(0).atMost(1_000_000);
  }

  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(1_000_000);
  }
}
