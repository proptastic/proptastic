package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A domain says how to write its values, {@code .writtenAs(…)}, so a type proptastic can't write
 * itself still pins as source, not by seed (decision 95).
 */
class WrittenAsTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
  }

  /** A class, not a record, whose {@code toString} is not source: proptastic can't write it. */
  static final class Cents {
    final long amount;

    Cents(long amount) {
      this.amount = amount;
    }

    static Cents parse(String text) {
      return new Cents(Long.parseLong(text.replace("¢", "")));
    }

    @Override
    public String toString() {
      return amount + "¢";
    }
  }

  record Basket(String owner, List<Cents> prices) {}

  private static Domain<Cents> cents() {
    return longs().atLeast(0).atMost(1_000).map(Cents::new);
  }

  private static Domain<Cents> writtenCents() {
    return cents().writtenAs(amount -> "Cents.parse(\"" + amount + "\")");
  }

  private static PropertyFailure failure(Runnable run) {
    return assertThrows(PropertyFailure.class, run::run);
  }

  @Test
  void withoutAFormTheSeedIsThePin() {
    var failed =
        failure(() -> forAll(cents()).seed(1).check(amount -> assertTrue(amount.amount < 7)));
    assertEquals(Optional.empty(), failed.pin());
    assertTrue(failed.report().contains("// no source form for this input"), failed.report());
  }

  @Test
  void aFormWritesThePin() {
    var failed =
        failure(
            () -> forAll(writtenCents()).seed(1).check(amount -> assertTrue(amount.amount < 7)));
    assertEquals(Optional.of(".example(Cents.parse(\"7¢\"))"), failed.pin());
    assertEquals("amount = 7¢", failed.input());
  }

  @Test
  void aValueKeepsItsFormInsideARecordAndAList() {
    var baskets = domain(elements("ann", "bob"), lists(writtenCents()), Basket::new);
    var failed =
        failure(
            () -> forAll(baskets).seed(1).check(basket -> assertTrue(basket.prices().isEmpty())));
    assertEquals(
        Optional.of(".example(new Basket(\"ann\", List.of(Cents.parse(\"0¢\"))))"), failed.pin());
  }

  @Test
  void mapKeepsAFormWhenItReturnsTheValueAndLosesItForANewOne() {
    var same = writtenCents().map(amount -> amount);
    var kept = failure(() -> forAll(same).seed(1).check(amount -> assertTrue(amount.amount < 7)));
    assertEquals(Optional.of(".example(Cents.parse(\"7¢\"))"), kept.pin());

    var doubled = writtenCents().map(amount -> new Cents(amount.amount * 2));
    var lost =
        failure(() -> forAll(doubled).seed(1).check(amount -> assertTrue(amount.amount < 7)));
    assertEquals(Optional.empty(), lost.pin());
  }

  @Test
  void aFormThatThrowsLeavesNoSourceForm() {
    var broken =
        cents()
            .writtenAs(
                amount -> {
                  throw new IllegalStateException("can't write " + amount);
                });
    var failed =
        failure(() -> forAll(broken).seed(1).check(amount -> assertTrue(amount.amount < 7)));
    assertEquals(Optional.empty(), failed.pin());
  }

  @Test
  void aFormDrawsWhatTheDomainDrawsAndLeavesOutWhatItIsTold() {
    var plain = integers().atLeast(0).atMost(9);
    var written = plain.writtenAs(number -> "Ids.of(" + number + ")");
    assertEquals(plain.shape(), written.shape());
    var failed =
        failure(
            () ->
                forAll(written.excluding(0, 1))
                    .seed(1)
                    .check(number -> assertTrue(number < 2 || number > 4)));
    assertEquals(Optional.of(".example(Ids.of(2))"), failed.pin());
  }

  @Test
  void aStepsArgumentKeepsItsForm() {
    var steps =
        steps(() -> new long[1])
            .step("add", writtenCents(), (total, amount) -> total[0] += amount.amount)
            .invariant("under a dollar", total -> total[0] < 100);
    var failed = failure(() -> forAll(steps).seed(1).check());
    assertTrue(failed.pin().orElseThrow().contains("Cents.parse(\""), failed.pin().orElseThrow());
  }
}
