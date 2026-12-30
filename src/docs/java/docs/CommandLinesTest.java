package docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every {@code proptastic …} line the docs show is one the command takes, by the CLI's own
 * declarations: {@code docs/src/data/cli/commands.json}, proptastic-rs's {@code docs/commands.json}
 * at the commit {@code pin.json} names, which the command reference pages are written from. A line
 * typed in a shell block, and a {@code rerun:}, {@code Next:} or {@code reproduce:} a capture
 * prints, names a command the CLI has, only options that command takes, a value where an option
 * needs one, and a value among its choices where it has them. A page that showed an option that
 * doesn't exist fails here, as mutastic's DocsCommandsTest holds its docs.
 */
class CommandLinesTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** The code blocks commands are typed in. */
  private static final Set<String> SHELLS = Set.of("sh", "bash", "shell", "console", "");

  /** What a capture prints before a command to run: a failure's replay and rerun lines, a summary's Next. */
  private static final Pattern PRINTED =
      Pattern.compile(
          "(?:replay:|rerun:|reproduce:|or propose:|done when:|Next:|·)\\s+(?<command>proptastic [^·]+)");

  /** A variable set for the command, `PROPTASTIC_SEED=0x1 `, or a prompt, `$ `, before it. */
  private static final Pattern BEFORE = Pattern.compile("^(?:\\$\\s+)?(?:[A-Z_]+=\\S+\\s+)*");

  @Test
  void theCopyIsTheFileThePinNames() throws IOException, NoSuchAlgorithmException {
    var pin = JSON.readTree(Files.readString(cli().resolve("pin.json")));
    var copy = Files.readAllBytes(cli().resolve("commands.json"));
    var sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(copy));
    assertThat(sum)
        .as("docs/src/data/cli/commands.json isn't the file pin.json names: scripts/pin-cli.sh")
        .isEqualTo(pin.get("sha256").asString());
    assertThat(declarations().get("schema").asString()).isEqualTo("proptastic.commands/v1");
  }

  @Test
  void everyCommandLineTheDocsShowParses() throws IOException {
    var model = declarations();
    var failures = new ArrayList<String>();
    var shown = shown();
    for (var line : shown) {
      parsed(model, words(line.text())).ifPresent(why -> failures.add(line.where() + ": " + why));
    }
    assertThat(failures).isEmpty();
    // The guides that show the command line come with the docs plan's slices 9 to 13; until then a
    // capture's rerun line is the one, and the reference's examples are checked below.
    assertThat(shown).as("command lines found in the docs").isNotEmpty();
  }

  /** The reference's own examples parse too: each command's, and each option's. */
  @Test
  void everyExampleTheReferenceShowsParses() {
    var model = declarations();
    var failures = new ArrayList<String>();
    for (var command : model.get("commands")) {
      for (var example : command.get("examples")) {
        var line = example.get("commandLine").asString();
        parsed(model, words(line)).ifPresent(why -> failures.add(line + ": " + why));
      }
    }
    for (var option : model.get("options")) {
      for (var example : option.get("examples")) {
        var line = example.get("commandLine").asString();
        parsed(model, words(line)).ifPresent(why -> failures.add(line + ": " + why));
      }
    }
    assertThat(failures).isEmpty();
  }

  @Test
  void aLineTheCommandWouldRefuseIsCaught() {
    var model = declarations();
    assertThat(parsed(model, words("proptastic rnu"))).contains("no command rnu");
    assertThat(parsed(model, words("proptastic run --for=30m"))).contains("run takes no --for");
    assertThat(parsed(model, words("proptastic run --format=xml"))).isPresent();
    assertThat(parsed(model, words("proptastic run --replay=yes"))).isPresent();
    assertThat(parsed(model, words("proptastic run --only=a --replay=pt1_50f2b393_1"))).isEmpty();
    assertThat(parsed(model, words("proptastic fuzz --for"))).isPresent();
    assertThat(parsed(model, words("proptastic run --report=json:out/r.json -- --offline")))
        .isEmpty();
    assertThat(parsed(model, words("proptastic example c4f1a2b9e --propose --reason='why'")))
        .isEmpty();
  }

  /** A line, and where it is: its page and line number. */
  private record Shown(String where, String text) {}

  /** What a help or version line asks, which the command answers before reading options. */
  private static final Set<String> ANSWERED = Set.of("--help", "-h", "--version", "-V", "help");

  /** A word, quoted or not: `'a b'` is one, its quotes taken off after. */
  private static final Pattern WORD = Pattern.compile("(?:'[^']*'|\"[^\"]*\"|[^\\s'\"])+");

  /** A command, as its declarations have it: its name, and the options it takes. */
  private record Line(JsonNode model, String command, List<String> takes) {}

  /** Why `words`, a command line, isn't one the CLI takes; none when it is. */
  static Optional<String> parsed(JsonNode model, List<String> words) {
    if (words.size() < 2 || !words.get(0).equals("proptastic")) {
      return Optional.of("not a proptastic command");
    }
    var name = words.get(1);
    if (ANSWERED.contains(name)) {
      return Optional.empty();
    }
    var command = named(model.get("commands"), name);
    if (command == null) {
      return Optional.of("no command " + name);
    }
    var takes = new ArrayList<String>();
    command.get("options").forEach(option -> takes.add(option.asString()));
    return options(new Line(model, name, takes), words.subList(2, words.size()));
  }

  /** Why `words`, the line's words after its command, aren't options it takes. */
  private static Optional<String> options(Line line, List<String> words) {
    for (int at = 0; at < words.size(); at++) {
      var word = words.get(at);
      if (word.equals("--")) {
        return line.command().equals("run")
            ? Optional.empty()
            : Optional.of(line.command() + " takes no build arguments");
      }
      if (!word.startsWith("--") || word.equals("--help")) {
        continue;
      }
      var why = option(line, word, at + 1 < words.size() ? words.get(at + 1) : "");
      if (why.isPresent()) {
        return why;
      }
      at += word.contains("=") || kind(line.model(), word).equals("flag") ? 0 : 1;
    }
    return Optional.empty();
  }

  /** Why `word`, with `next` the word after it, isn't an option the line's command takes. */
  private static Optional<String> option(Line line, String word, String next) {
    var name = nameOf(word);
    if (!line.takes().contains(name)) {
      return Optional.of(line.command() + " takes no " + name);
    }
    if (kind(line.model(), name).equals("flag")) {
      // the one flag that may have a value, and only a replay token (decision 226)
      boolean fits = !word.contains("=") || word.startsWith("--replay=pt1_");
      return fits ? Optional.empty() : Optional.of(name + " takes no value");
    }
    var value = word.contains("=") ? word.substring(word.indexOf('=') + 1) : next;
    return value.isEmpty() ? Optional.of(name + " needs a value") : chosen(line, name, value);
  }

  /** Why `value` isn't one of the option `name`'s choices, where it has them. */
  private static Optional<String> chosen(Line line, String name, String value) {
    var choices = new ArrayList<String>();
    var declared = Objects.requireNonNull(named(line.model().get("options"), name), name);
    declared.get("choices").forEach(choice -> choices.add(choice.asString()));
    var chosen = name.equals("--report") ? value.split(":", 2)[0] : value;
    return choices.isEmpty() || choices.contains(chosen)
        ? Optional.empty()
        : Optional.of(name + " takes " + choices + ", not " + value);
  }

  private static String nameOf(String word) {
    return word.contains("=") ? word.substring(0, word.indexOf('=')) : word;
  }

  private static String kind(JsonNode model, String word) {
    var declared = named(model.get("options"), nameOf(word));
    return declared == null ? "value" : declared.get("kind").asString();
  }

  /** The entry of `entries` whose `name` is `name`. */
  private static @Nullable JsonNode named(JsonNode entries, String name) {
    for (var entry : entries) {
      if (entry.get("name").asString().equals(name)) {
        return entry;
      }
    }
    return null;
  }

  /** `line` split as a shell splits it: a quoted part kept together, its quotes taken off. */
  static List<String> words(String line) {
    var words = new ArrayList<String>();
    var found = WORD.matcher(line);
    while (found.find()) {
      words.add(found.group().replaceAll("'([^']*)'|\"([^\"]*)\"", "$1$2"));
    }
    return words;
  }

  /** Every command line the pages show: typed in a shell block, or printed by a capture. */
  private static List<Shown> shown() throws IOException {
    var shown = new ArrayList<Shown>();
    for (var page : pages()) {
      var lines = Files.readAllLines(page, StandardCharsets.UTF_8);
      String block = null;
      for (int number = 0; number < lines.size(); number++) {
        var line = lines.get(number);
        var fence = line.strip();
        if (fence.startsWith("```")) {
          block = block == null ? fence.substring(3).split("\\s", 2)[0] : null;
          continue;
        }
        if (block == null) {
          continue;
        }
        var where = setting("docs.dir").relativize(page) + ":" + (number + 1);
        command(block, line).ifPresent(text -> shown.add(new Shown(where, text)));
      }
    }
    return shown;
  }

  /** The command line on `line` of a block of `kind`, if there's one. */
  private static Optional<String> command(String kind, String line) {
    var typed = BEFORE.matcher(line.strip()).replaceFirst("");
    if (SHELLS.contains(kind) && typed.startsWith("proptastic ")) {
      return Optional.of(typed.replaceAll("\\s+#.*$", "").strip());
    }
    var printed = PRINTED.matcher(line);
    return printed.find() ? Optional.of(printed.group("command").strip()) : Optional.empty();
  }

  private static List<Path> pages() throws IOException {
    try (Stream<Path> paths = Files.walk(setting("docs.dir"))) {
      return paths
          .filter(path -> path.toString().endsWith(".md") || path.toString().endsWith(".mdx"))
          .sorted()
          .toList();
    }
  }

  private static JsonNode declarations() {
    try {
      return JSON.readTree(Files.readString(cli().resolve("commands.json")));
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Path cli() {
    return setting("docs.cli");
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
