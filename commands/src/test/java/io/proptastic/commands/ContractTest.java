package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The commands held to the contract the CLI is held to: each command's options are the contract's,
 * but those {@link Options#LEFT_OUT} says, so a plugin, which takes its options from {@link
 * Options}, can't drift from the CLI; and the failures' codes and exits are the contract's errors.
 */
class ContractTest {
  private static final JsonNode CONTRACT = read();

  @Test
  void doctorsChecksAreTheContractsInItsOrder() {
    var checks = new ArrayList<String>();
    for (var check : CONTRACT.get("output").get("doctor").get("checks")) {
      checks.add(check.get("id").asString() + " " + check.get("level").asString());
    }
    assertThat(Arrays.stream(Checkup.Check.values()))
        .extracting(check -> check.spelled() + (check.broken() ? " broken" : " improve"))
        .containsExactlyElementsOf(checks);
  }

  @Test
  void eachCommandTakesTheContractsOptionsButTheOnesLeftOut() {
    var commands = new ArrayList<String>();
    for (var command : CONTRACT.get("commands")) {
      var name = command.get("name").asString();
      commands.add(name);
      var options = new ArrayList<String>();
      for (var option : command.get("options")) {
        var bare = option.asString().substring(2);
        if (!Options.LEFT_OUT.containsKey(bare)) {
          options.add(bare);
        }
      }
      assertThat(Options.COMMANDS.get(name)).as("%s's options", name).isEqualTo(options);
    }
    assertThat(Options.COMMANDS.keySet()).containsExactlyInAnyOrderElementsOf(commands);
  }

  @Test
  void eachOptionIsAFlagRepeatedOrAValueAsTheContractSays() {
    var flags = new ArrayList<String>();
    var repeated = new ArrayList<String>();
    for (var option : CONTRACT.get("options")) {
      var bare = option.get("name").asString().substring(2);
      switch (option.get("kind").asString()) {
        case "flag" -> flags.add(bare);
        case "repeated" -> repeated.add(bare);
        default -> assertThat(option.get("kind").asString()).isEqualTo("value");
      }
    }
    assertThat(Options.FLAGS).containsExactlyInAnyOrderElementsOf(flags);
    assertThat(Options.REPEATED).containsExactlyInAnyOrderElementsOf(repeated);
  }

  @Test
  void theOptionsLeftOutAreTheContractsOwn() {
    var named = new ArrayList<String>();
    CONTRACT
        .get("options")
        .forEach(option -> named.add(option.get("name").asString().substring(2)));
    assertThat(named).containsAll(Options.LEFT_OUT.keySet());
  }

  @Test
  void theFailuresAreTheContractsErrorsWithTheirExits() {
    var codes = new ArrayList<String>();
    var exits = new ArrayList<Integer>();
    for (var error : CONTRACT.get("errors")) {
      codes.add(error.get("code").asString());
      exits.add(error.get("exit").asInt());
    }
    List<Failure.Code> ours = Arrays.asList(Failure.Code.values());
    assertThat(ours).extracting(Failure.Code::spelled).isEqualTo(codes);
    assertThat(ours).extracting(Failure.Code::exit).isEqualTo(exits);
  }

  @Test
  void theDecisionTheCommandsFollowIsThere() {
    var ids = new ArrayList<Integer>();
    CONTRACT.get("decisions").forEach(decision -> ids.add(decision.get("id").asInt()));
    assertThat(ids).contains(102);
  }

  private static JsonNode read() {
    try {
      var file = Path.of(System.getProperty("contract"));
      return JsonMapper.shared().readTree(Files.readString(file, StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
