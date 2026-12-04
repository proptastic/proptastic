package io.proptastic.commands;

import java.util.ArrayList;

/**
 * How a build plugin writes a command a person can type, where the CLI would write {@code
 * proptastic run --only='SortTest#sorts'}: Gradle's {@code ./gradlew proptasticRun
 * -Pproptastic.only='SortTest#sorts'}, Maven's {@code mvn proptastic:run
 * -Dproptastic.only='SortTest#sorts'}. Each command the commands offer is written this way.
 *
 * @param prefix what comes before a command's name: {@code ./gradlew :core:proptastic}
 * @param goal whether the command's name follows as a goal, {@code proptastic:run}, rather than
 *     capitalised into a task's name, {@code proptasticRun}
 * @param option how an option starts: {@code -P} or {@code -D}
 * @param after what follows every command, such as Maven's {@code -pl core}
 */
public record Spelling(String prefix, boolean goal, String option, String after) {
  /**
   * {@code command} with {@code options}, each as the CLI writes it, {@code --only=X} or {@code
   * --propose}, and the words a command takes as options too, {@code --id=c4f1a2b9e}.
   */
  public String command(String command, String... options) {
    var words = new ArrayList<String>();
    words.add(
        goal
            ? prefix + ":" + command
            : prefix + Character.toUpperCase(command.charAt(0)) + command.substring(1));
    for (var given : options) {
      words.add(option(given));
    }
    if (!after.isEmpty()) {
      words.add(after);
    }
    return String.join(" ", words);
  }

  /** {@code --only=X} as {@code -Pproptastic.only=X}, the value quoted for a shell. */
  private String option(String given) {
    var name = given.substring(2);
    int equals = name.indexOf('=');
    if (equals < 0) {
      return option + "proptastic." + Options.camel(name);
    }
    var value = name.substring(equals + 1);
    return option + "proptastic." + Options.camel(name.substring(0, equals)) + "=" + value;
  }

  /** {@code --name=value}, the value quoted for a shell. */
  static String given(String name, String value) {
    return "--" + name + "=" + Text.quoted(value);
  }
}
