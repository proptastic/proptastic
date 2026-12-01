package tla;

import static io.proptastic.Proptastic.assume;
import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.step;
import static io.proptastic.Proptastic.steps;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.Steps;
import io.proptastic.core.PropertyFailure;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Spike: the settling bank's steps, each checked against the TLA+ spec's state graph. */
class BankFollowsTheSpecTest {
  private static final Path HERE =
      Path.of(System.getProperty("docs.source", "src/docs/java"), "tla");
  private static final Path OUT = Path.of("build", "tla-spike");

  /** The bank as TLC labels its states. */
  static String label(SettlingBank bank) {
    var pending =
        bank.pending.stream()
            .map(transfer -> "<<" + transfer.to() + ", " + transfer.amount() + ">>")
            .collect(Collectors.joining(", ", "<<", ">>"));
    return "/\\ pending = %s\n/\\ balance = (alice :> %d @@ bob :> %d)"
        .formatted(pending, bank.balance("alice"), bank.balance("bob"));
  }

  /** Inside the constants Bank was checked with: a total of 4 or less, 2 transfers pending. */
  static boolean within(SettlingBank bank) {
    long total =
        bank.balances.values().stream().mapToLong(Long::longValue).sum()
            + bank.pending.stream().mapToLong(SettlingBank.Pending::amount).sum();
    return total <= 4 && bank.pending.size() <= 2;
  }

  static Steps<SettlingBank> theBank(SettlingBank.Kind kind, TlaSpec<SettlingBank> spec) {
    return steps(() -> new SettlingBank(kind))
        .step("deposit", people(), amounts(), (bank, to, amount) -> bank.deposit(to, amount))
        .step("withdraw", people(), amounts(), (bank, from, amount) -> bank.withdraw(from, amount))
        .step(
            "transfer",
            people(),
            people(),
            amounts(),
            (bank, from, to, amount) -> {
              assume(!from.equals(to));
              bank.transfer(from, to, amount);
            })
        .step("settle", (Steps.Step0<SettlingBank>) SettlingBank::settle)
        .follows(spec);
  }

  static io.proptastic.Domain<String> people() {
    return elements("alice", "bob");
  }

  static io.proptastic.Domain<Long> amounts() {
    return longs().atLeast(1).atMost(2);
  }

  private static TlaSpec<SettlingBank> spec(StateGraph graph) {
    return new TlaSpec<>(
        "Bank", graph, BankFollowsTheSpecTest::label, BankFollowsTheSpecTest::within);
  }

  @Test
  void theBankFollowsTheSpec() throws IOException {
    long read = System.nanoTime();
    var graph = StateGraph.read(HERE.resolve("bank.dot"));
    long loaded = System.nanoTime() - read;
    var spec = spec(graph);
    long started = System.nanoTime();
    forAll(theBank(SettlingBank.Kind.RIGHT, spec)).tries(1000).check();
    long took = System.nanoTime() - started;
    int steps = spec.checked + spec.left;
    write(
        "pass.txt",
        "every step was one spec Bank allows, on 1,000 runs (%d of 4 actions, %d of %d edges"
                .formatted(spec.actions.size(), spec.reached.size(), graph.edges())
            + " reached, %d of %d changing steps left the model); TLC checked Bank: 2 people,"
                .formatted(spec.left, steps)
            + " amounts 1–2, total ≤ 4, 2 pending, %d states\n".formatted(graph.states())
            + "graph loaded in %.1f ms; 1,000 runs in %.0f ms; %d settles the spec allowed in more than one order\n"
                .formatted(loaded / 1e6, took / 1e6, spec.ambiguous));
  }

  @Test
  void aLeakyBankIsCaught() throws IOException {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () -> forAll(theBank(SettlingBank.Kind.LEAKY, spec(graph()))).seed(0x5eed).check());
    write("leaky.txt", String.valueOf(failure.getMessage()));
  }

  @Test
  void aBankThatSettlesTwiceIsCaught() throws IOException {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(theBank(SettlingBank.Kind.SETTLES_TWICE, spec(graph())))
                    .seed(0x5eed)
                    .check());
    write("twice.txt", String.valueOf(failure.getMessage()));
  }

  @Test
  void thePinsReplay() throws IOException {
    var leaky =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(theBank(SettlingBank.Kind.LEAKY, spec(graph())))
                    .example(
                        step("deposit", "alice", 1L),
                        step("transfer", "alice", "bob", 1L),
                        step("withdraw", "alice", 1L))
                    .tries(0)
                    .check());
    var twice =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(theBank(SettlingBank.Kind.SETTLES_TWICE, spec(graph())))
                    .example(
                        step("deposit", "bob", 1L),
                        step("transfer", "bob", "alice", 1L),
                        step("settle"))
                    .tries(0)
                    .check());
    write("pins.txt", leaky.getMessage() + "\n\n" + twice.getMessage());
  }

  private static StateGraph graph() throws IOException {
    return StateGraph.read(HERE.resolve("bank.dot"));
  }

  private static void write(String name, String text) throws IOException {
    Files.createDirectories(OUT);
    Files.writeString(OUT.resolve(name), text);
  }
}
