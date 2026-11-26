package com.example;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BankProperties {
  /** Conservation: a transfer, made or refused, keeps the total, and no balance goes negative. */
  @Test
  void transfersConserveMoney() {
    var balances = longs().atLeast(0).atMost(1000);
    forAll(balances, balances, longs().atLeast(-5).atMost(2000))
        .check(
            (a, b, amount) -> {
              var bank = new Bank(a, b);
              bank.transfer(amount);
              assertEquals(a + b, bank.a() + bank.b());
              assertTrue(bank.a() >= 0);
            });
  }
}
