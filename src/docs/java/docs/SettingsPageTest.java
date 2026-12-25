package docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Report;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Settings page is generated from {@link Setting}, the table the library reads its settings
 * through: docs/src/data/settings.json is that table as the page renders it, and this test fails
 * while the committed file differs. {@code just docs-output} writes it again; read the diff.
 *
 * <p>It also holds every page to the table: each {@code PROPTASTIC_…} variable, {@code
 * -Dproptastic.…} or {@code systemProperty("proptastic.…")} a page shows must be a setting, or a
 * variable the command's installers read (docs/public/install.sh and install.ps1, which the Install
 * page names), or a compile symbol the contract says to define, and the Settings page must list
 * each group of settings once.
 */
class SettingsPageTest {
  private static final Pattern NAMED =
      Pattern.compile(
          "(?<variable>\\bPROPTASTIC_[A-Z_]+)"
              + "|-D(?<flag>proptastic\\.[a-z.]*[a-z])"
              + "|systemProperty\\(\"(?<property>proptastic\\.[a-z.]*[a-z])\"");

  /** An option as the contract names it, {@code "--no-shrink"}. */
  private static final Pattern OPTION = Pattern.compile("\"--(?<option>[a-z][a-z-]*)\"");

  /** A compile symbol as the contract says to define it, {@code define PROPTASTIC_SWITCH_POINTS}. */
  private static final Pattern DEFINED =
      Pattern.compile("(?i:defin\\w*) `?(?<symbol>PROPTASTIC_[A-Z_]+)");

  private static final Pattern GROUP = Pattern.compile("<SettingsGroup group=\"(?<group>\\w+)\"");

  /** The table, as the page reads it. */
  static Map<String, Object> model() {
    var model = new LinkedHashMap<String, Object>();
    model.put(
        "source",
        "Generated from io.proptastic.core.Setting by docs.SettingsPageTest:"
            + " `just docs-output` writes it again.");
    model.put("settings", Arrays.stream(Setting.values()).map(SettingsPageTest::entry).toList());
    model.put("limits", limits());
    return model;
  }

  private static Map<String, Object> entry(Setting setting) {
    var entry = new LinkedHashMap<String, Object>();
    entry.put("env", setting.env());
    entry.put("property", setting.property());
    entry.put("group", setting.group().name());
    entry.put("takes", setting.takes());
    entry.put("default", setting.byDefault());
    entry.put("meaning", setting.meaning());
    return entry;
  }

  /** The numbers behind the settings, which no setting changes. */
  private static List<Map<String, Object>> limits() {
    var limits = new ArrayList<Map<String, Object>>();
    limits.add(limit("Tries a property makes unless it says", Settings.TRIES_BY_DEFAULT));
    limits.add(
        limit(
            "Tries a stateful property makes for each step, unless it says",
            Settings.TRIES_FOR_EACH_STEP));
    limits.add(
        limit(
            "The fewest tries a stateful property makes, unless it says",
            Settings.STATEFUL_TRIES_AT_LEAST));
    limits.add(
        limit("Times each property's tries, in the `nightly` profile", Settings.NIGHTLY_FACTOR));
    limits.add(
        limit("The most runs shrinking spends on one counterexample", Settings.SHRINK_BUDGET));
    limits.add(
        limit("Width a failure's line may reach, unless `COLUMNS` says", Report.WIDTH_BY_DEFAULT));
    limits.add(limit("The narrowest width `COLUMNS` can set", Report.NARROWEST));
    return limits;
  }

  private static Map<String, Object> limit(String what, int value) {
    var limit = new LinkedHashMap<String, Object>();
    limit.put("what", what);
    limit.put("value", value);
    return limit;
  }

  @Test
  void theSettingsPageIsTheTable() throws IOException {
    var json =
        JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .build()
                .writeValueAsString(model())
            + "\n";
    var file = setting("docs.data").resolve("settings.json");
    if (Boolean.getBoolean("docs.write")) {
      Files.writeString(file, json);
    }
    assertEquals(
        json,
        Files.exists(file) ? Files.readString(file) : "",
        "docs/src/data/settings.json is stale: run just docs-output, and read the diff");
  }

  @Test
  void theSettingsPageListsEachGroupOnce() throws IOException {
    var page = Files.readString(setting("docs.dir").resolve("reference/settings.mdx"));
    var shown = new ArrayList<String>();
    var group = GROUP.matcher(page);
    while (group.find()) {
      shown.add(group.group("group"));
    }
    var groups = Arrays.stream(Setting.Group.values()).map(Enum::name).toList();
    assertEquals(groups, shown, "the Settings page's groups, in order");
  }

  @Test
  void everySettingAPageNamesIsOne() throws IOException {
    var known =
        Arrays.stream(Setting.values())
            .flatMap(setting -> Stream.of(setting.property(), setting.env()))
            .collect(Collectors.toCollection(HashSet::new));
    known.addAll(installers());
    known.addAll(options());
    known.addAll(defines());
    var pages = pages();
    assertTrue(!pages.isEmpty(), "no pages");
    for (var page : pages) {
      var named = NAMED.matcher(Files.readString(page));
      while (named.find()) {
        var name =
            Stream.of(named.group("variable"), named.group("flag"), named.group("property"))
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow();
        assertTrue(known.contains(name), page.getFileName() + " names " + name + ": no setting");
      }
    }
  }

  /**
   * The build plugins' options, each a {@code -Dproptastic.<name>} on Maven (decision 102): the
   * contract's options, and the words a command takes, {@code property}, {@code outcome} and {@code
   * id}, each named in camel case, {@code noShrink}. A page may name them beside the settings.
   */
  private static Set<String> options() throws IOException {
    var contract = Files.readString(setting("docs.root").resolve("contract/v1.json"));
    var options =
        new HashSet<String>(List.of("proptastic.property", "proptastic.outcome", "proptastic.id"));
    var named = OPTION.matcher(contract);
    while (named.find()) {
      var camel = new StringBuilder();
      var words = named.group("option").split("-", -1);
      camel.append(words[0]);
      for (int index = 1; index < words.length; index++) {
        camel
            .append(Character.toUpperCase(words[index].charAt(0)))
            .append(words[index].substring(1));
      }
      options.add("proptastic." + camel);
    }
    return options;
  }

  /**
   * The compile symbols the contract says to define, such as Unity's {@code
   * PROPTASTIC_NO_SWITCH_POINTS}: names a reader defines for the compiler, not settings read at run
   * time, so a page may name them beside the settings.
   */
  private static Set<String> defines() throws IOException {
    var contract = Files.readString(setting("docs.root").resolve("contract/v1.json"));
    var symbols = new HashSet<String>();
    var defined = DEFINED.matcher(contract);
    while (defined.find()) {
      symbols.add(defined.group("symbol"));
    }
    return symbols;
  }

  /** The variables the command's installers read, {@code PROPTASTIC_HOME} and the rest. */
  private static Set<String> installers() throws IOException {
    var read = new HashSet<String>();
    for (var name : List.of("install.sh", "install.ps1")) {
      var variable = NAMED.matcher(Files.readString(setting("docs.public").resolve(name)));
      while (variable.find()) {
        if (variable.group("variable") != null) {
          read.add(variable.group("variable"));
        }
      }
    }
    return read;
  }

  /** Every page under docs/src/content/docs. */
  private static List<Path> pages() throws IOException {
    var extensions = Set.of(".md", ".mdx");
    try (Stream<Path> paths = Files.walk(setting("docs.dir"))) {
      return paths
          .filter(path -> extensions.stream().anyMatch(path.toString()::endsWith))
          .sorted()
          .toList();
    }
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
