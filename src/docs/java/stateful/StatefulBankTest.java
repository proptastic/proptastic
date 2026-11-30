package stateful;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.Domain;
import io.proptastic.core.PropertyFailure;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Spike: the bank as a stateful test, with a model, preconditions and invariants. */
class StatefulBankTest {
  /** The system and its model: what each balance and the total should be. */
  static final class Accounts {
    final LeakyBank bank = new LeakyBank();
    final Map<String, Long> model = new HashMap<>();
    long paidIn;
    long paidOut;

    long modelBalance(String name) {
      return model.getOrDefault(name, 0L);
    }
  }

  static Domain<String> people() {
    return elements("alice", "bob");
  }

  static Domain<Long> amounts() {
    return longs().atLeast(1).atMost(100);
  }

  static Stateful<Accounts> bank() {
    return Stateful.of(Accounts::new)
        .step(
            "deposit",
            List.of(people(), amounts()),
            (s, args) -> {
              var to = (String) args.get(0);
              long amount = (Long) args.get(1);
              s.bank.deposit(to, amount);
              s.model.merge(to, amount, Long::sum);
              s.paidIn += amount;
            })
        .step(
            "withdraw",
            List.of(people(), amounts()),
            (s, args) -> {
              var from = (String) args.get(0);
              long amount = (Long) args.get(1);
              long before = s.bank.balance(from);
              s.bank.withdraw(from, amount);
              if (s.modelBalance(from) >= amount) {
                s.model.merge(from, -amount, Long::sum);
              }
              s.paidOut += before - s.bank.balance(from);
            })
        .step(
            "transfer",
            List.of(people(), people(), amounts()),
            (s, args) -> {
              var from = (String) args.get(0);
              var to = (String) args.get(1);
              long amount = (Long) args.get(2);
              s.bank.transfer(from, to, amount);
              if (s.modelBalance(from) >= amount) {
                s.model.merge(from, -amount, Long::sum);
                s.model.merge(to, amount, Long::sum);
              }
            })
        .requires(s -> s.bank.total() > 0)
        .invariant("money is conserved", s -> s.bank.total() == s.paidIn - s.paidOut)
        .invariant(
            "no balance goes below zero",
            s -> List.of("alice", "bob").stream().allMatch(name -> s.bank.balance(name) >= 0))
        .invariant(
            "the bank agrees with the model",
            s ->
                List.of("alice", "bob").stream()
                    .allMatch(name -> s.bank.balance(name) == s.modelBalance(name)));
  }

  @Test
  void spike() throws Exception {
    var out = new StringBuilder();
    System.setProperty("proptastic.replay", "false");
    for (long seed : new long[] {1, 2, 3, 4, 5, 6, 7, 8, 0x5eed}) {
      var failure =
          assertThrows(
              PropertyFailure.class,
              () -> forAll(bank().runs()).seed(seed).check(run -> run.verify()));
      out.append("---- seed ").append(seed).append('\n').append(failure.getMessage()).append('\n');
    }
    var pinned =
        bank()
            .replay(
                Stateful.call("deposit", "alice", 1L),
                Stateful.call("transfer", "alice", "bob", 1L),
                Stateful.call("withdraw", "alice", 1L));
    try {
      pinned.verify();
      out.append("---- pinned: passed\n");
    } catch (AssertionError e) {
      out.append("---- pinned: failed\n").append(e.getMessage()).append('\n');
    }
    Files.writeString(
        Path.of(System.getProperty("user.home"), "corpus-scratch/swift/work/stateful.txt"), out);
  }
}
