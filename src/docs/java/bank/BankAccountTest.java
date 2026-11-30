package bank;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/a-bank-account.md, step by step. */
class BankAccountTest {

  // ---- step 1: one transfer keeps the total

  // snippet: step-1
  @Test
  void aTransferKeepsTheTotal() {
    forAll(balances(), balances(), amounts())
        .check(
            (aliceHas, bobHas, amount) -> {
              var bank = new Bank();
              bank.open("alice", aliceHas);
              bank.open("bob", bobHas);
              long totalBefore = bank.total();

              bank.transfer("alice", "bob", amount);

              assertEquals(totalBefore, bank.total());
            });
  }

  // end snippet

  // snippet: balances-and-amounts
  static Domain<Long> balances() {
    return longs().atLeast(0).atMost(1_000_000);
  }

  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(1_000_000);
  }

  // end snippet

  // ---- step 2: the same property, on a bank with a bug in it

  // snippet: an-example-test
  @Test
  void aTransferOf100KeepsTheTotal() {
    var bank = new BankWithAFee();
    bank.open("alice", 1000);
    bank.open("bob", 0);

    bank.transfer("alice", "bob", 100);

    assertEquals(1000, bank.total());
  }

  // end snippet

  @Tag("failing")
  // snippet: step-2
  @Test
  void aTransferWithAFeeKeepsTheTotal() {
    forAll(balances(), balances(), amounts())
        .check(
            (aliceHas, bobHas, amount) -> {
              var bank = new BankWithAFee();
              bank.open("alice", aliceHas);
              bank.open("bob", bobHas);
              long totalBefore = bank.total();

              bank.transfer("alice", "bob", amount);

              assertEquals(totalBefore, bank.total());
            });
  }

  // end snippet

  // ---- step 3: a list of transfers keeps the total

  // snippet: step-3
  @Test
  void transfersKeepTheTotal() {
    forAll(lists(transfers()).ofSize(atMost(20)))
        .check(
            transfers -> {
              var bank = new Bank();
              bank.open("alice", 100);
              bank.open("bob", 100);
              long totalBefore = bank.total();

              for (var transfer : transfers) {
                transfer.applyTo(bank);
              }

              assertEquals(totalBefore, bank.total());
            });
  }

  // end snippet

  // snippet: transfers
  static Domain<Transfer> transfers() {
    return domain(people(), people(), smallAmounts(), Transfer::new);
  }

  static Domain<String> people() {
    return elements("alice", "bob");
  }

  static Domain<Long> smallAmounts() {
    return longs().atLeast(1).atMost(200);
  }

  // end snippet

  // ---- step 4: a rule checked after every step, whatever ran

  // snippet: step-4
  @Test
  void noBalanceGoesBelowZero() {
    forAll(lists(operations()).ofSize(atMost(20)))
        .check(
            operations -> {
              var bank = new Bank();
              bank.open("alice", 100);
              bank.open("bob", 100);

              for (var operation : operations) {
                operation.applyTo(bank);

                assertThat(bank.balance("alice")).isNotNegative();
                assertThat(bank.balance("bob")).isNotNegative();
              }
            });
  }

  // end snippet

  // snippet: operations
  static Domain<Operation> operations() {
    return oneOf(deposits(), withdrawals(), transfers());
  }

  static Domain<Deposit> deposits() {
    return domain(people(), smallAmounts(), Deposit::new);
  }

  static Domain<Withdrawal> withdrawals() {
    return domain(people(), smallAmounts(), Withdrawal::new);
  }

  // end snippet
}
