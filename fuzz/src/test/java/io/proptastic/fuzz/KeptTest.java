package io.proptastic.fuzz;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.Fuzzing;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A search's kept inputs are in a folder named as every per-property name is (decision 90), and a
 * property keeps at most the cap, the least useful going first (decision 99).
 */
class KeptTest {
  @org.junit.jupiter.api.io.TempDir Path root;

  private static final String PROPERTY = "a.B#c()";

  private static TypedChoices input(long... values) {
    return TypedChoices.untyped(values);
  }

  private static Fuzzing.Result searched(
      boolean found, List<TypedChoices> kept, List<Integer> reached) {
    var progress = new Fuzzing.Progress(1, 1, kept.size(), 0, 0, 0);
    return new Fuzzing.Result(progress, found, null, kept, reached);
  }

  private List<TypedChoices> read(Kept kept) {
    return kept.read(PROPERTY);
  }

  @Test
  void underTheCapEveryInputIsKept() {
    var kept = new Kept(root, 3);
    kept.write(PROPERTY, searched(false, List.of(input(1), input(2)), List.of(1, 1)));
    kept.write(PROPERTY, searched(false, List.of(input(3)), List.of(1)));
    assertThat(read(kept)).containsExactlyInAnyOrder(input(1), input(2), input(3));
  }

  @Test
  void pastTheCapTheLeastUsefulGoFirst() {
    var kept = new Kept(root, 3);
    kept.write(PROPERTY, searched(false, List.of(input(9, 9)), List.of(1)));
    var next = List.of(input(1), input(2, 2, 2), input(3, 3), input(4), input(5));
    kept.write(PROPERTY, searched(false, next, List.of(5, 1, 1, 1, 7)));
    // 9 9 reached nothing new this search; of the rest, the most features, then the shortest
    assertThat(read(kept)).containsExactlyInAnyOrder(input(5), input(1), input(4));
  }

  @Test
  void anInputTheSearchDidntKeepGoesBeforeOneItKept() {
    var kept = new Kept(root, 2);
    kept.write(PROPERTY, searched(false, List.of(input(7), input(8)), List.of(1, 1)));
    kept.write(PROPERTY, searched(false, List.of(input(7), input(1)), List.of(1, 1)));
    assertThat(read(kept)).containsExactlyInAnyOrder(input(7), input(1));
  }

  @Test
  void aSearchThatFoundACounterexampleDropsNothingItDidntRun() {
    var kept = new Kept(root, 2);
    kept.write(PROPERTY, searched(false, List.of(input(7), input(8)), List.of(1, 1)));
    kept.write(PROPERTY, searched(true, List.of(input(1)), List.of(3)));
    assertThat(read(kept)).containsExactlyInAnyOrder(input(7), input(8));
  }

  @Test
  void aCapOfNoneKeepsNone() throws Exception {
    var kept = new Kept(root, 0);
    kept.write(PROPERTY, searched(false, List.of(input(1)), List.of(1)));
    assertThat(read(kept)).isEmpty();
    try (var files = Files.list(root)) {
      assertThat(files).isEmpty();
    }
  }

  private final Kept kept = new Kept(Kept.BY_DEFAULT, Settings.FUZZ_KEEP_BY_DEFAULT);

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
