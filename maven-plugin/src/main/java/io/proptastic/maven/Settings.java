package io.proptastic.maven;

import io.proptastic.core.Setting;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import org.apache.maven.model.Plugin;
import org.codehaus.plexus.util.xml.Xpp3Dom;

/**
 * The plugin's settings for a module: each {@code PROPTASTIC_*} setting, named in its {@code
 * <configuration>} as the Gradle extension names it, {@code corpusRecord}; a {@code
 * -Dproptastic.<name>} beats the pom, as an option beats a setting (decision 102).
 */
final class Settings {
  private Settings() {}

  /** {@code PROPTASTIC_CORPUS_RECORD}'s name in the configuration, {@code corpusRecord}. */
  static String name(Setting setting) {
    var words =
        setting.env().substring("PROPTASTIC_".length()).toLowerCase(Locale.ROOT).split("_", -1);
    var name = new StringBuilder(words[0]);
    for (int index = 1; index < words.length; index++) {
      name.append(Character.toUpperCase(words[index].charAt(0))).append(words[index].substring(1));
    }
    return name.toString();
  }

  /** Each setting the pom or a user property gives, by its variable. */
  static Map<String, String> of(Plugin plugin, Properties user) {
    var configuration = (Xpp3Dom) plugin.getConfiguration();
    var settings = new LinkedHashMap<String, String>();
    for (var setting : Setting.values()) {
      var name = name(setting);
      var given = user.getProperty("proptastic." + name);
      if (given == null && configuration != null && configuration.getChild(name) != null) {
        given = configuration.getChild(name).getValue();
      }
      if (given != null && !given.isBlank()) {
        settings.put(setting.env(), given.strip());
      }
    }
    return settings;
  }
}
