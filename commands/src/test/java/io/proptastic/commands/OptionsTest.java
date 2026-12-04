package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What a plugin was asked, by the CLI's names, and each name as a plugin spells it. */
class OptionsTest {
  @Test
  void anOptionsLastValueIsTakenAndARepeatedOnesEvery() {
    var given = new LinkedHashMap<String, List<String>>();
    given.put("seed", List.of("0x1", "0x2"));
    given.put("only", List.of("a", "", "b"));
    given.put("tries", List.of(""));
    given.put("replay", List.of(""));
    given.put("no-shrink", List.of("false"));
    var options = Options.of(given);
    assertThat(options.value("seed")).contains("0x2");
    assertThat(options.values("only")).containsExactly("a", "b");
    assertThat(options.value("tries")).as("blank is not given").isEmpty();
    assertThat(options.values("at")).isEmpty();
    assertThat(options.flag("replay")).as("a flag given bare").isTrue();
    assertThat(options.flag("no-shrink")).isFalse();
    assertThat(options.flag("statistics")).isFalse();
  }

  @Test
  void aNameIsCamelCaseInAPluginAndDashedInTheCli() {
    assertThat(Options.camel("no-shrink")).isEqualTo("noShrink");
    assertThat(Options.camel("seed")).isEqualTo("seed");
    assertThat(Options.dashed("noShrink")).isEqualTo("no-shrink");
    for (var options : Options.COMMANDS.values()) {
      for (var name : options) {
        assertThat(Options.dashed(Options.camel(name))).isEqualTo(name);
      }
    }
  }
}
