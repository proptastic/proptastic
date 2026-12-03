package io.proptastic.fuzz;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** A search's kept inputs are in a folder named as every per-property name is (decision 90). */
class KeptTest {
  private final Kept kept = new Kept(Kept.BY_DEFAULT);

  @Test
  void aPropertysFolderIsItsGoldenName() {
    assertThat(kept.dir("bank.BankAccountTest#aTransferWithAFeeKeepsTheTotal()"))
        .isEqualTo(
            Path.of(
                ".proptastic",
                "fuzz",
                "bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114"));
  }

  @Test
  void idsThatDifferOnlyInCaseOrInWhatIsReplacedHaveFoldersOfTheirOwn() {
    assertThat(lowered(kept.dir("com.example.Foo#check()")))
        .isNotEqualTo(lowered(kept.dir("com.example.foo#check()")));
    assertThat(kept.dir("Foo#a b()")).isNotEqualTo(kept.dir("Foo#a_b()"));
  }

  /** The path as a system that ignores case sees it. */
  private static String lowered(Path dir) {
    return dir.toString().toLowerCase(Locale.ROOT);
  }
}
