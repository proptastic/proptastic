package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** proptastic-rs's overridden tests: what the build or a chain beat, said as the CLI says it. */
class OverriddenTest {
  private static Options asked(String... options) {
    var given = new LinkedHashMap<String, List<String>>();
    for (var option : options) {
      var parts = option.substring(2).split("=", 2);
      given.put(parts[0], List.of(parts.length == 2 ? parts[1] : ""));
    }
    return Options.of(given);
  }

  private static Manifest.Property ran(String method, String seed, String seeded, long tries) {
    return ran(method, seed, seeded, tries, "local");
  }

  private static Manifest.Property ran(
      String method, String seed, String seeded, long tries, String profile) {
    return new Manifest.Property(
        "SortTest#" + method + "()",
        "SortTest",
        method,
        "SortTest#" + method + "()",
        "integers",
        seed,
        seeded,
        tries,
        profile,
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  private static List<Overridden> overridden(Options options, Manifest.Property... ran) {
    return Overridden.of(
        options, Arrays.stream(ran).map(each -> new Overridden.Ran(each, false)).toList());
  }

  @Test
  void whatWasAskedAndRanSaysNothing() {
    var property = ran("a", "0x5eed", "setting", 50);
    assertThat(overridden(asked("--seed=0x05EED", "--tries=50", "--profile=local"), property))
        .isEmpty();
    assertThat(overridden(asked(), property)).isEmpty();
  }

  @Test
  void theBuildsTriesBeatTheOptionForEveryProperty() {
    var first = ran("a", "0x1", "random", 1000);
    var second = ran("b", "0x2", "random", 1000);
    var found = overridden(asked("--tries=50"), first, second);
    assertThat(found).hasSize(1);
    assertThat(found.get(0).said())
        .isEqualTo("the build sets proptastic.tries=1000, which wins over --tries=50");
    assertThat(found.get(0).event()).containsEntry("by", "build");
    assertThat(found.get(0).event().get("properties"))
        .isEqualTo(List.of("SortTest#a()", "SortTest#b()"));
    var replay = overridden(asked("--replay"), first, ran("c", "0x3", "random", 0));
    assertThat(replay.get(0).said())
        .isEqualTo(
            "the build sets proptastic.tries=1000 for SortTest#a(), which wins over --replay");
  }

  @Test
  void aChainsSeedAndTheBuildsProfileAreSaidApart() {
    var chained = ran("a", "0x77", "chain", 100);
    var nightly = ran("b", "0x5eed", "setting", 100, "nightly");
    var found = overridden(asked("--seed=0x5eed", "--profile=pr"), chained, nightly);
    assertThat(found)
        .extracting(Overridden::said)
        .containsExactly(
            "SortTest#a() fixes its seed in the chain, .seed(0x77), which wins over --seed=0x5eed",
            "the build sets proptastic.profile=local for SortTest#a(), which wins over"
                + " --profile=pr",
            "the build sets proptastic.profile=nightly for SortTest#b(), which wins over"
                + " --profile=pr");
    var both = overridden(asked("--seed=0x1"), chained, ran("c", "0x77", "chain", 1));
    assertThat(both.get(0).said())
        .isEqualTo(
            "SortTest#a() and SortTest#c() fix their seed in the chain, .seed(0x77), which wins"
                + " over --seed=0x1");
    assertThat(both.get(0).event()).containsEntry("by", "chain");
  }

  @Test
  void aSavedCounterexampleFailingAgainRanFromItsOwnSeed() {
    var saved = ran("a", "0x1b86", "setting", 100);
    assertThat(Overridden.of(asked("--seed=0x5eed"), List.of(new Overridden.Ran(saved, true))))
        .isEmpty();
    assertThat(overridden(asked("--seed=0x5eed"), saved)).hasSize(1);
  }
}
