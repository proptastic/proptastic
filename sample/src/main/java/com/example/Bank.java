package com.example;

/** Two accounts; a transfer moves money only if the payer has it. */
public final class Bank {
  private long a;
  private long b;

  public Bank(long a, long b) {
    this.a = a;
    this.b = b;
  }

  public boolean transfer(long amount) {
    if (amount <= 0 || a < amount) {
      return false;
    }
    a -= amount;
    b += amount;
    return true;
  }

  public long a() {
    return a;
  }

  public long b() {
    return b;
  }
}
