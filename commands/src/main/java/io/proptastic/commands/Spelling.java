package io.proptastic.commands;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * How a command a person can type is written: the CLI's {@code proptastic run
 * --only='SortTest#sorts()'}, a Gradle task's {@code ./gradlew proptasticRun
 * -Pproptastic.only='SortTest#sorts()'}, or a Maven goal's {@code ./mvnw proptastic:run
 * -Dproptastic.only='SortTest#sorts()'}. Every command the commands offer is written this way, so a
 * plugin's output names its own tasks.
 *
 * @param prefix what comes before a command's name: {@code proptastic}, {@code ./gradlew
 *     :core:proptastic} or {@code ./mvnw proptastic}
 * @param style how the name and the options follow it
 * @param after what follows every command, such as Maven's {@code -pl core}; empty for none
 */
public record Spelling(String prefix, Style style, String after) {
  /** The CLI's own: what proptastic-rs prints. */
  public static final Spelling CLI = new Spelling("proptastic", Style.CLI, "");

  /** How a command's name and its options are written. */
  public enum Style {
    /** {@code proptastic run --only=X}: a word, the words a command takes, and its options. */
    CLI,
    /** {@code ./gradlew proptasticRun -Pproptastic.only=X}: a task, options as properties. */
    TASK,
    /** {@code ./mvnw proptastic:run -Dproptastic.only=X}: a goal, options as properties. */
    GOAL
  }

  /**
   * {@code command} with {@code words}, each as the CLI writes it after the command's name: an
   * option {@code --only=X} or {@code --propose}, its value already quoted for a shell, or a word
   * the command takes, such as {@code example}'s id, as the option of its name, {@code --id=X}. An
   * option given more than once is one property, its values a comma apart, as a build keeps only
   * one of two properties with the same name.
   */
  public String command(String command, String... words) {
    var written = new ArrayList<String>();
    written.add(name(command));
    for (var word : style == Style.CLI ? List.of(words) : joined(words)) {
      written.add(word(command, word));
    }
    if (!after.isEmpty()) {
      written.add(after);
    }
    return String.join(" ", written);
  }

  /**
   * The build's own command that runs every test of the source {@code sets}, each by the task of
   * its name, whether or not it's up to date: {@code ./gradlew test --rerun} or {@code ./mvnw
   * test}, and {@code ./mvnw verify} where {@code integration}, as Failsafe runs those after it.
   */
  String tests(List<String> sets, boolean integration) {
    var build = prefix.substring(0, prefix.length() - "proptastic".length());
    if (style == Style.TASK) {
      int space = build.lastIndexOf(' ') + 1;
      var tasks = sets.stream().map(set -> build.substring(space) + set + " --rerun").toList();
      return build.substring(0, space) + String.join(" ", tasks);
    }
    return build + (integration ? "verify" : "test");
  }

  /** {@code words}, the values of each repeated option in its first one, a comma apart. */
  private static List<String> joined(String... words) {
    var joined = new LinkedHashMap<String, String>();
    for (var word : words) {
      int equals = word.indexOf('=');
      var name = equals < 0 ? word : word.substring(0, equals);
      joined.merge(
          name,
          word,
          // two quoted values become one: the first's closing quote and the next's opening one go
          (had, next) -> (had + "," + next.substring(equals + 1)).replace("','", ","));
    }
    return List.copyOf(joined.values());
  }

  private String name(String command) {
    return switch (style) {
      case CLI -> prefix + " " + command;
      case TASK -> prefix + Character.toUpperCase(command.charAt(0)) + command.substring(1);
      case GOAL -> prefix + ":" + command;
    };
  }

  /** {@code --only=X} as this style writes it. */
  private String word(String command, String word) {
    var given = word.substring(2);
    int equals = given.indexOf('=');
    var name = equals < 0 ? given : given.substring(0, equals);
    var value = equals < 0 ? "" : given.substring(equals);
    if (style == Style.CLI) {
      return words(command).contains(name) ? value.substring(1) : word;
    }
    return (style == Style.TASK ? "-P" : "-D") + "proptastic." + Options.camel(name) + value;
  }

  private static List<String> words(String command) {
    return Options.WORDS.getOrDefault(command, List.of());
  }
}
