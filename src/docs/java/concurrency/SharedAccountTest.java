package concurrency;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.lock;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.record;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;
import static io.proptastic.Proptastic.thread;

import io.proptastic.Domain;
import io.proptastic.Steps;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class SharedAccountTest {
  // snippet: concurrency-steps
  /** Steps on an account that {@code open} makes, guarded by {@code lock}. */
  static Steps<Account> anAccount(Function<ReentrantLock, Account> open) {
    return steps(() -> open.apply(lock("account")))
        .step("deposit", amounts(), Account::deposit)
        .step("withdraw", amounts(), SharedAccountTest::withdraw);
  }

  /** A withdrawal, recording whether the account paid it. */
  static void withdraw(Account account, long amount) {
    record(account.withdraw(amount));
  }

  // end snippet

  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(100);
  }

  // snippet: concurrency-check
  @Test
  @Tag("failing")
  void withdrawalsAtOnceKeepTheBooks() {
    forAll(anAccount(lock -> new SharedAccount(100, lock))).threads(2).check();
  }

  // end snippet

  // snippet: concurrency-pinned
  @Test
  @Tag("failing")
  void withdrawalsAtOnceKeepTheBooksPinned() {
    forAll(anAccount(lock -> new SharedAccount(100, lock)))
        .threads(2)
        .example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))
        .tries(0)
        .check();
  }

  // end snippet

  // snippet: concurrency-first
  @Test
  @Tag("failing")
  void withdrawalsFromAnEmptyAccountKeepTheBooks() {
    forAll(anAccount(lock -> new SharedAccount(0, lock))).threads(2).check();
  }

  // end snippet

  // snippet: concurrency-follows
  @Test
  @Tag("failing")
  void withdrawalsAtOnceFollowAPlainAccount() {
    forAll(anAccount(lock -> new TrustingAccount(100, lock)))
        .threads(2)
        .follows(() -> new PlainAccount(100));
  }

  // end snippet

  // snippet: concurrency-follows-fixed
  @Test
  void theFixFollowsAPlainAccount() {
    forAll(anAccount(lock -> new HeldAccount(100, lock)))
        .threads(2)
        .follows(() -> new PlainAccount(100));
  }

  // end snippet

  // snippet: concurrency-fixed
  @Test
  void theFixKeepsTheBooks() {
    forAll(anAccount(lock -> new HeldAccount(100, lock)))
        .threads(2)
        .example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))
        .check();
  }
  // end snippet
}
