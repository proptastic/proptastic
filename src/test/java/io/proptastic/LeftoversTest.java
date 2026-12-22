package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Corpus;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import io.proptastic.core.Store;
import io.proptastic.core.TypedChoices;
import io.proptastic.testing.OwnFolders;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.io.TempDir;

/**
 * Each test has folders of its own ({@link OwnFolders}), so what an earlier run left in the folders
 * the tests once shared is never read: a run against a deliberately broken copy of the code
 * (mutastic's) saved counterexamples and corpus entries there that failed the next run of the real
 * code. Here the leftover is an input only it fails on, planted where a test would once have read
 * it.
 */
class LeftoversTest {
  /** The one input the property fails on: random tries all but never draw it. */
  private static final long LEFTOVER = 666_666_667L;

  private static final long MOST = 1_000_000_000L;

  /** The property's corpus is its own id's. */
  private static final String CORPUS_KEY = "id.leftover";

  /** The folders every test once shared, from the project's directory, as the build runs them. */
  private static final List<Path> SHARED_DIRS =
      List.of(Path.of("build", "proptastic-test"), Path.of("build", "proptastic"));

  private static final Path SHARED_CORPUS = Settings.CORPUS_BY_DEFAULT;

  @TempDir Path elsewhere;

  /** A saved counterexample is the test's: its class and signature. */
  private String savedKey = "";

  @BeforeEach
  void named(TestInfo test) {
    savedKey =
        LeftoversTest.class.getName() + "#" + test.getTestMethod().orElseThrow().getName() + "()";
  }

  /** The folders once shared that this test made by planting, deleted after it. */
  private final List<Path> made = new ArrayList<>();

  @AfterEach
  void asBefore() throws IOException {
    for (var dir : SHARED_DIRS) {
      Files.deleteIfExists(new Store(dir).file(savedKey));
    }
    deleteAll(Corpus.of(SHARED_CORPUS, CORPUS_KEY).dir());
    for (var folder : made) {
      deleteAll(folder);
    }
    for (var setting : List.of(Settings.REPLAY, Settings.DIR, Settings.CORPUS, Settings.SHRINK)) {
      System.clearProperty(setting);
    }
  }

  private static void deleteAll(Path folder) throws IOException {
    if (Files.exists(folder)) {
      try (var paths = Files.walk(folder)) {
        for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
          Files.delete(path);
        }
      }
    }
  }

  private static Domain<Long> numbers() {
    return longs().atLeast(0).atMost(MOST);
  }

  private static void check() {
    forAll(numbers()).id("leftover").check(number -> assertThat(number).isNotEqualTo(LEFTOVER));
  }

  /** A saved counterexample and a corpus entry of the leftover, under {@code dir} and corpus. */
  private void plant(Path dir, Path corpus) {
    var leftover = TypedChoices.of(new long[] {LEFTOVER}, new long[] {MOST});
    new Store(dir).save(savedKey, 1, leftover);
    Corpus.of(corpus, CORPUS_KEY)
        .add(leftover, "number = " + LEFTOVER, Corpus.fingerprint(numbers().shape()));
  }

  @Test
  void aLeftoverInTheFoldersOnceSharedIsNeverRead() {
    for (var folder : List.of(SHARED_DIRS.get(0), SHARED_DIRS.get(1), Path.of(".proptastic"))) {
      if (!Files.exists(folder)) {
        made.add(folder);
      }
    }
    for (var dir : SHARED_DIRS) {
      plant(dir, SHARED_CORPUS);
    }
    System.setProperty(Settings.REPLAY, "true");
    check();
  }

  /** The planted counterexample is one a run reads, where the run's folder is. */
  @Test
  void aSavedLeftoverFailsTheRunWhoseFolderItIsIn() {
    plant(elsewhere.resolve("run"), elsewhere.resolve("unused"));
    System.setProperty(Settings.REPLAY, "true");
    System.setProperty(Settings.DIR, elsewhere.resolve("run").toString());
    var failed = assertThrows(PropertyFailure.class, LeftoversTest::check);
    assertEquals("number = " + LEFTOVER, failed.input());
  }

  /** The planted corpus entry is one a run tries, where the run's corpus is. */
  @Test
  void aLeftoverCorpusEntryFailsTheRunWhoseCorpusItIsIn() {
    plant(elsewhere.resolve("unused"), elsewhere.resolve("corpus"));
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, elsewhere.resolve("corpus").toString());
    var failed = assertThrows(PropertyFailure.class, LeftoversTest::check);
    assertEquals("number = " + LEFTOVER, failed.input());
  }

  /**
   * Settings are read from the JVM's arguments, so a runner's set later aren't taken as the start.
   */
  @Test
  void theStartIsWhatTheJvmWasStartedWith() {
    assertThat(
            OwnFolders.startedWith(
                List.of(
                    "-Xmx1g",
                    "-Dproptastic.seed=0x1",
                    "-Dproptastic.shrink",
                    "-Dproptastic.probes=3",
                    "-Dother=1")))
        .containsExactly(entry("proptastic.seed", "0x1"), entry("proptastic.shrink", ""));
  }

  /**
   * Each test starts with nothing in the folders the library reads, and none of them is a folder
   * once shared. With the corpus off, as mutastic's runs have it, there is no corpus to read.
   */
  @Test
  void eachTestsFoldersAreItsOwnAndEmpty() {
    var settings = Settings.fromSystem(1, OptionalLong.empty(), Optional.empty());
    var folders = new ArrayList<>(List.of(settings.dir()));
    settings.corpus().ifPresent(folders::add);
    for (var read : folders) {
      var folder = read.toAbsolutePath();
      assertThat(folder).doesNotExist();
      for (var shared : List.of(SHARED_DIRS.get(0), SHARED_DIRS.get(1), SHARED_CORPUS)) {
        assertThat(folder.startsWith(shared.toAbsolutePath())).as("%s", folder).isFalse();
      }
    }
  }

  /**
   * A setting a test leaves behind, as one stopped before its {@code @AfterEach} does, or one a
   * runner set while the JVM ran, such as mutastic's {@code proptastic.shrink=false} for a mutant's
   * run, is gone when the next test starts: the tests of shrinking would fail without it.
   */
  @Test
  void aSettingLeftBehindIsGoneForTheNextTest() {
    System.setProperty(Settings.SHRINK, "false");
    System.setProperty(Settings.CORPUS, elsewhere.toString());
    OwnFolders.startFresh(elsewhere.resolve("next"), Map.of());
    assertThat(System.getProperty(Settings.SHRINK))
        .isEqualTo(OwnFolders.atStart().get(Settings.SHRINK));
    assertThat(System.getProperty(OwnFolders.DIR))
        .isEqualTo(elsewhere.resolve("next").resolve("run").toString());
    assertThat(System.getProperty(OwnFolders.CORPUS))
        .isEqualTo(elsewhere.resolve("next").resolve("corpus").toString());
  }

  /**
   * With the corpus turned off from the environment, as mutastic's runs turn it off, the next test
   * gets no corpus folder, and a corpus a test left behind is gone all the same.
   */
  @Test
  void aCorpusLeftBehindIsGoneWithTheCorpusOff() {
    System.setProperty(Settings.CORPUS, elsewhere.toString());
    OwnFolders.startFresh(elsewhere.resolve("next"), Map.of(Setting.CORPUS.env(), "off"));
    assertThat(System.getProperty(OwnFolders.DIR))
        .isEqualTo(elsewhere.resolve("next").resolve("run").toString());
    assertThat(System.getProperty(OwnFolders.CORPUS))
        .isEqualTo(OwnFolders.atStart().get(Settings.CORPUS));
  }
}
