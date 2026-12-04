package io.proptastic.gradle;

import io.proptastic.commands.Options;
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
    return Options.asked(command, name -> providers.gradleProperty(name).getOrNull());
  }

  /** The line as the CLI would have it typed: the command, then each option given. */
  static List<String> args(String command, Options options) {
    return Options.args(command, options);
  }

  /** The variables proptastic reads from the build's own environment. */
  static Map<String, String> environment() {
    return System.getenv();
  }
}
