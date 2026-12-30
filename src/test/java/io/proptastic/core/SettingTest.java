package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Every setting is an environment variable, which Java also reads as a system property that wins
 * over it. Each test hands the library an environment of its own, with no system property set, so
 * the build's own settings (Gradle passes {@code proptastic.dir}) can't stand in for the variable
 * under test.
 */
class SettingTest {
  private final Map<Setting, String> before = new HashMap<>();

  @BeforeEach
  void noSystemProperties() {
    for (var setting : Setting.values()) {
      var said = System.clearProperty(setting.property());
      if (said != null) {
        before.put(setting, said);
      }
    }
  }

  @AfterEach
  void asBefore() {
    for (var setting : Setting.values()) {
      System.clearProperty(setting.property());
    }
    before.forEach((setting, said) -> System.setProperty(setting.property(), said));
  }

  /** The settings a property that says {@code .tries(100)} runs with, in {@code environment}. */
  private static Settings in(Map<String, String> environment) {
    return Settings.from(100, OptionalLong.empty(), Optional.empty(), environment);
  }

  @Test
  void eachPropertyIsItsVariableInLowerCase() {
    var variables = new HashSet<String>();
    for (var setting : Setting.values()) {
      assertThat(setting.env()).matches("PROPTASTIC_[A-Z]+(?:_[A-Z]+)*");
      assertThat(setting.property())
          .isEqualTo(
              "proptastic."
                  + setting.env().substring(11).toLowerCase(Locale.ROOT).replace('_', '.'));
      assertThat(variables.add(setting.env())).as("two settings named %s", setting.env()).isTrue();
      assertThat(setting.takes()).isNotBlank();
      assertThat(setting.byDefault()).isNotBlank();
      assertThat(setting.meaning()).isNotBlank();
    }
    assertThat(Setting.CORPUS_RECORD.property()).isEqualTo("proptastic.corpus.record");
  }

  @Test
  void theSystemPropertyWinsOverTheVariable() {
    System.setProperty(Setting.TRIES.property(), "3");
    assertThat(in(Map.of("PROPTASTIC_TRIES", "7")).tries()).isEqualTo(3);
  }

  @Test
  void aBlankSystemPropertyLeavesItToTheVariable() {
    System.setProperty(Setting.TRIES.property(), " ");
    assertThat(in(Map.of("PROPTASTIC_TRIES", " 7 ")).tries()).isEqualTo(7);
    assertThat(Setting.TRIES.value(Map.of("PROPTASTIC_TRIES", "  "))).isNull();
  }

  @Test
  void neitherLeavesTheDefaults() {
    var settings = in(Map.of());
    assertThat(settings.seed()).isEmpty();
    assertThat(settings.tries()).isEqualTo(100);
    assertThat(settings.shrink()).isTrue();
    assertThat(settings.replay()).isTrue();
    assertThat(settings.corpus()).contains(Settings.CORPUS_BY_DEFAULT);
    assertThat(settings.record()).isFalse();
    assertThat(settings.budget()).isEmpty();
    assertThat(settings.profile()).isEqualTo(Settings.Profile.LOCAL);
    assertThat(settings.log()).isEmpty();
    assertThat(Statistics.onRequest(Map.of())).isFalse();
    assertThat(Agent.on(Map.of())).isFalse();
    assertThat(Events.on(Map.of())).isTrue();
  }

  @Test
  void seed() {
    assertThat(in(Map.of("PROPTASTIC_SEED", "0x5eed")).seed()).hasValue(0x5eed);
  }

  @Test
  void aBadSeedNamesTheVariable() {
    assertThatThrownBy(() -> in(Map.of("PROPTASTIC_SEED", "12345")))
        .hasMessageStartingWith("proptastic: PROPTASTIC_SEED is 12345, which isn't a seed.");
    System.setProperty(Setting.SEED.property(), "12345");
    assertThatThrownBy(() -> in(Map.of()))
        .hasMessageStartingWith(
            "proptastic: the system property proptastic.seed is 12345, which isn't a seed.");
  }

  @Test
  void tries() {
    assertThat(in(Map.of("PROPTASTIC_TRIES", "7")).tries()).isEqualTo(7);
  }

  @Test
  void redraws() {
    assertThat(Settings.redraws(Map.of())).isEqualTo(20);
    assertThat(Settings.redraws(Map.of("PROPTASTIC_REDRAWS", "50"))).isEqualTo(50);
    assertThat(Settings.redraws(Map.of("PROPTASTIC_REDRAWS", "0"))).isZero();
  }

  @Test
  void fuzzKeep() {
    assertThat(Settings.fuzzKeep(Map.of())).isEqualTo(1_000);
    assertThat(Settings.fuzzKeep(Map.of("PROPTASTIC_FUZZ_KEEP", "50"))).isEqualTo(50);
    assertThat(Settings.fuzzKeep(Map.of("PROPTASTIC_FUZZ_KEEP", "0"))).isZero();
    assertThatThrownBy(() -> Settings.fuzzKeep(Map.of("PROPTASTIC_FUZZ_KEEP", "-1")))
        .hasMessage(
            "proptastic: PROPTASTIC_FUZZ_KEEP is -1, and takes a whole number: the most inputs a"
                + " search keeps for a property, or 0 for none");
  }

  @Test
  void redrawsAreAWholeNumber() {
    for (var said : new String[] {"-1", "many", "2.5"}) {
      assertThatThrownBy(() -> Settings.redraws(Map.of("PROPTASTIC_REDRAWS", said)))
          .hasMessage(
              "proptastic: PROPTASTIC_REDRAWS is %s, and takes a whole number: how many times each"
                      .formatted(said)
                  + " value is drawn afresh, or 0 for none");
    }
  }

  @Test
  void shrink() {
    assertThat(in(Map.of("PROPTASTIC_SHRINK", "false")).shrink()).isFalse();
  }

  @Test
  void replay() {
    assertThat(in(Map.of("PROPTASTIC_REPLAY", "false")).replay()).isFalse();
  }

  @Test
  void dir() {
    assertThat(in(Map.of("PROPTASTIC_DIR", "out/counterexamples")).dir())
        .isEqualTo(Path.of("out/counterexamples"));
  }

  @Test
  void corpus() {
    assertThat(in(Map.of("PROPTASTIC_CORPUS", "kept")).corpus()).contains(Path.of("kept"));
    assertThat(in(Map.of("PROPTASTIC_CORPUS", "off")).corpus()).isEmpty();
  }

  @Test
  void corpusRecord() {
    assertThat(in(Map.of("PROPTASTIC_CORPUS_RECORD", "true")).record()).isTrue();
    var nightly = Map.of("PROPTASTIC_PROFILE", "nightly", "PROPTASTIC_CORPUS_RECORD", "false");
    assertThat(in(nightly).record()).isFalse();
  }

  @Test
  void budget() {
    assertThat(in(Map.of("PROPTASTIC_BUDGET", "2s")).budget()).contains(Duration.ofSeconds(2));
  }

  @Test
  void profile() {
    var settings = in(Map.of("PROPTASTIC_PROFILE", "pr"));
    assertThat(settings.profile()).isEqualTo(Settings.Profile.PR);
    assertThat(settings.tries()).isEqualTo(in(Map.of()).tries());
  }

  @Test
  void statistics() {
    assertThat(Statistics.onRequest(Map.of("PROPTASTIC_STATISTICS", "on"))).isTrue();
  }

  @Test
  void tokens() {
    for (var on : List.of("on", "ON", "true", "1")) {
      assertThat(Settings.printsTokens(Map.of("PROPTASTIC_TOKENS", on))).as(on).isTrue();
    }
    assertThat(Settings.printsTokens(Map.of("PROPTASTIC_TOKENS", "off"))).isFalse();
    assertThat(Settings.printsTokens(Map.of())).isFalse();
  }

  @Test
  void certainty() {
    assertThat(Settings.certainty(Map.of())).isEqualTo(1e-9);
    assertThat(Settings.certainty(Map.of("PROPTASTIC_CERTAINTY", "1e-6"))).isEqualTo(1e-6);
    assertThat(Settings.certainty(Map.of("PROPTASTIC_CERTAINTY", "0.05"))).isEqualTo(0.05);
  }

  @Test
  void certaintyIsAChanceAbove0AndAtMostAOneInTwenty() {
    for (var said : List.of("0", "0.06", "1", "-1e-9", "NaN", "one in a billion")) {
      assertThatThrownBy(() -> Settings.certainty(Map.of("PROPTASTIC_CERTAINTY", said)))
          .hasMessage(
              "proptastic: PROPTASTIC_CERTAINTY is "
                  + said
                  + ", and takes a chance above 0 and at most 0.05: how often a require call may"
                  + " be wrong, such as 1e-9");
    }
  }

  @Test
  void incomplete() {
    assertThat(Settings.incompleteFails(Map.of())).isFalse();
    assertThat(Settings.incompleteFails(Map.of("PROPTASTIC_INCOMPLETE", "report"))).isFalse();
    assertThat(Settings.incompleteFails(Map.of("PROPTASTIC_INCOMPLETE", "fail"))).isTrue();
    assertThatThrownBy(() -> Settings.incompleteFails(Map.of("PROPTASTIC_INCOMPLETE", "pass")))
        .hasMessage(
            "proptastic: PROPTASTIC_INCOMPLETE is pass, and takes report or fail: what a property"
                + " does with a share require can't tell");
  }

  @Test
  void numbers() {
    assertThat(Settings.namesNumbers(Map.of())).isTrue();
    assertThat(Settings.namesNumbers(Map.of("PROPTASTIC_NUMBERS", "named"))).isTrue();
    assertThat(Settings.namesNumbers(Map.of("PROPTASTIC_NUMBERS", "decimal"))).isFalse();
  }

  @Test
  void numbersNoOtherWayAreRefusedAsThePropertyStarts() {
    assertThatThrownBy(() -> in(Map.of("PROPTASTIC_NUMBERS", "hex")))
        .hasMessage(
            "proptastic: PROPTASTIC_NUMBERS is hex, and takes named or decimal: how a failure"
                + " writes a whole number at its type's bound or near a power of two");
  }

  @Test
  void aLeanModelThatCantStartIsSkippedUnlessItsOffOrUnderCi() {
    var skip = "PROPTASTIC_MODEL_UNAVAILABLE_SKIP";
    assertThat(Settings.modelUnavailableSkips(Map.of())).isTrue();
    assertThat(Settings.modelUnavailableSkips(Map.of("CI", ""))).isTrue();
    assertThat(Settings.modelUnavailableSkips(Map.of(skip, "off"))).isFalse();
    assertThat(Settings.modelUnavailableSkips(Map.of("CI", "true"))).isFalse();
    assertThat(Settings.modelUnavailableSkips(Map.of("CI", "1", skip, "on"))).isTrue();
    assertThat(Settings.modelUnavailableSkips(Map.of("CI", "1", skip, "off"))).isFalse();
    assertThatThrownBy(() -> Settings.modelUnavailableSkips(Map.of(skip, "false")))
        .hasMessage(
            "proptastic: PROPTASTIC_MODEL_UNAVAILABLE_SKIP is false, and takes on or off: whether a"
                + " property whose Lean model can't start is skipped");
  }

  @Test
  void aSystemPropertyOnUnderCiSkipsALeanModelThatCantStart() {
    System.setProperty(Setting.MODEL_UNAVAILABLE_SKIP.property(), "on");
    assertThat(Settings.modelUnavailableSkips(Map.of("CI", "true"))).isTrue();
  }

  @Test
  void agent() {
    assertThat(Agent.on(Map.of("PROPTASTIC_AGENT", "1"))).isTrue();
  }

  @Test
  void events() {
    assertThat(Events.on(Map.of("PROPTASTIC_EVENTS", "false"))).isFalse();
  }

  @Test
  void log() {
    assertThat(in(Map.of("PROPTASTIC_LOG", "runs.tsv")).log()).contains(Path.of("runs.tsv"));
  }

  @Test
  void mutant() {
    assertThat(Setting.MUTANT.value(Map.of("PROPTASTIC_MUTANT", "m855c8e3c")))
        .isEqualTo("m855c8e3c");
  }

  @Test
  void corpusMatrix() {
    assertThat(Setting.CORPUS_MATRIX.value(Map.of("PROPTASTIC_CORPUS_MATRIX", "matrix.tsv")))
        .isEqualTo("matrix.tsv");
  }
}
