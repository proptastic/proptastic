package stateful;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;

import io.proptastic.Domain;
import io.proptastic.Steps;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class StatefulBankTest {
  // snippet: stateful-the-bank
  static Steps<Accounts> theBank() {
    return steps(Accounts::new)
        .step(
            "deposit", people(), amounts(), (accounts, to, amount) -> accounts.deposit(to, amount))
        .step(
            "withdraw",
            people(),
            amounts(),
            (accounts, from, amount) -> accounts.withdraw(from, amount))
        .step(
            "transfer",
            people(),
            people(),
            amounts(),
            (accounts, from, to, amount) -> accounts.transfer(from, to, amount))
        .when(accounts -> accounts.bank.total() > 0)
        .invariant(
            "money is conserved", accounts -> accounts.bank.total() == accounts.model.total())
        .invariant(
            "no balance goes below zero",
            accounts -> accounts.bank.balances().values().stream().allMatch(cents -> cents >= 0));
  }

  // end snippet

  static Domain<String> people() {
    return elements("alice", "bob");
  }

  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(100);
  }

  // snippet: stateful-check
  @Test
  @Tag("failing")
  void theBankKeepsItsBooks() {
    forAll(theBank()).check();
  }

  // end snippet

  // snippet: stateful-pinned
  @Test
  @Tag("failing")
  void theBankKeepsItsBooksPinned() {
    forAll(theBank())
        .example(
            step("deposit", "alice", 1L),
            step("transfer", "alice", "bob", 1L),
            step("withdraw", "alice", 1L))
        .tries(0)
        .check();
  }
  // end snippet
}
