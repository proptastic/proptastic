package io.proptastic.gradle;

import io.proptastic.commands.Options;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.gradle.api.provider.ProviderFactory;

/**
 * What a task was asked, by the CLI's names: each of its command's options as a {@code
 * -Pproptastic.<name>} property, the name in camel case. A repeated option takes its values a comma
 * apart, a comma inside parentheses kept, as an id's parameters have one.
 */
final class Asked {
  private Asked() {}

  /** {@code command}'s options as the properties give them. */
  static Options of(String command, ProviderFactory providers) {
    var given = new LinkedHashMap<String, List<String>>();
    var names = new ArrayList<String>(Options.COMMANDS.getOrDefault(command, List.of()));
    names.addAll(Options.WORDS.getOrDefault(command, List.of()));
    for (var name : names) {
      var value = providers.gradleProperty("proptastic." + Options.camel(name)).getOrNull();
      if (value != null) {
        given.put(name, Options.REPEATED.contains(name) ? split(value) : List.of(value));
      }
    }
    return Options.of(given);
  }

  /**
   * The line as the CLI would have it typed: the command, each word it takes as the option of its
   * name, {@code --property=X}, as a plugin spells it, then each option given.
   */
  static List<String> args(String command, Options options) {
    var args = new ArrayList<String>();
    args.add(command);
    for (var word : Options.WORDS.getOrDefault(command, List.of())) {
      options.value(word).ifPresent(value -> args.add("--" + word + "=" + value));
    }
    for (var name : Options.COMMANDS.getOrDefault(command, List.of())) {
      if (Options.FLAGS.contains(name)) {
        if (options.flag(name)) {
          args.add("--" + name);
        }
      } else {
        options.values(name).forEach(value -> args.add("--" + name + "=" + value));
      }
    }
    return args;
  }

  /** {@code a,b(int, int)} as {@code a} and {@code b(int, int)}. */
  static List<String> split(String value) {
    var values = new ArrayList<String>();
    int depth = 0;
    var current = new StringBuilder();
    for (int at = 0; at < value.length(); at++) {
      char character = value.charAt(at);
      depth += character == '(' ? 1 : character == ')' ? -1 : 0;
      if (character == ',' && depth <= 0) {
        values.add(current.toString().strip());
        current.setLength(0);
      } else {
        current.append(character);
      }
    }
    values.add(current.toString().strip());
    return values.stream().filter(each -> !each.isEmpty()).toList();
  }

  /** The variables proptastic reads from the build's own environment. */
  static Map<String, String> environment() {
    return System.getenv();
  }
}
