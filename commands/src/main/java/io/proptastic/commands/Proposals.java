package io.proptastic.commands;

import io.proptastic.core.ProjectFolder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The proposals, {@code .proptastic/proposals.yaml} under the project, {@code
 * proptastic.proposals/v1} (decision 68): examples proposed for a person to accept, each with all
 * it takes to pin it after a clean. Read leniently, a key it doesn't know skipped; written as the
 * decision says, a {@code - id:} line then a key a line, in mutastic's shape.
 */
final class Proposals {
  private Proposals() {}

  static final String FILE = ".proptastic/proposals.yaml";

  static final String HEADER =
      "# Examples proposed for a person to accept: proptastic example ID --accept";

  /** A line's number, from 1: ASCII digits, as the CLI reads it. */
  private static final Pattern LINE = Pattern.compile("[0-9]+");

  /** One proposed example. */
  record Proposal(
      String id,
      String property,
      Optional<Manifest.At> at,
      String code,
      String pin,
      String counterexample,
      String found,
      String when,
      String seed,
      String reason) {}

  /** The project's proposals; none when there's no file. */
  static List<Proposal> read(Path project) {
    var file = project.resolve(FILE);
    try {
      return parse(Files.readString(file, StandardCharsets.UTF_8));
    } catch (NoSuchFileException e) {
      return List.of();
    } catch (IOException | IllegalArgumentException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
  }

  /** Writes {@code proposals} to the project, or deletes the file when there are none. */
  static void write(Path project, List<Proposal> proposals) {
    var file = project.resolve(FILE);
    try {
      if (proposals.isEmpty()) {
        Files.deleteIfExists(file);
        return;
      }
      ProjectFolder.createDirectories(project.resolve(".proptastic"));
      Files.writeString(file, text(proposals), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't write " + FILE + ": " + e.getMessage());
    }
  }

  /** The file's text, holding {@code proposals}. */
  static String text(List<Proposal> proposals) {
    var text = new StringBuilder(HEADER).append("\nproposals:\n");
    for (var proposal : proposals) {
      text.append("  - id: ").append(proposal.id()).append('\n');
      line(text, "property", quoted(proposal.property()));
      proposal
          .at()
          .ifPresent(
              at -> {
                line(text, "at", quoted(at.toString()));
                line(text, "code", quoted(proposal.code()));
              });
      line(text, "pin", quoted(proposal.pin()));
      line(text, "counterexample", quoted(proposal.counterexample()));
      line(text, "found", proposal.found());
      line(text, "when", quoted(proposal.when()));
      line(text, "seed", quoted(proposal.seed()));
      line(text, "reason", quoted(proposal.reason()));
    }
    return text.toString();
  }

  private static void line(StringBuilder text, String key, String value) {
    text.append("    ").append(key).append(": ").append(value).append('\n');
  }

  /**
   * {@code value} in single quotes, a quote inside doubled; one with a line break in double quotes,
   * with {@code \n}, {@code \r}, {@code \t}, {@code \"} and {@code \\} escaped.
   */
  static String quoted(String value) {
    if (value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
      return "'" + value.replace("'", "''") + "'";
    }
    var out = new StringBuilder("\"");
    value
        .codePoints()
        .forEach(
            point -> {
              switch (point) {
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '"', '\\' -> out.append('\\').appendCodePoint(point);
                default -> out.appendCodePoint(point);
              }
            });
    return out.append('"').toString();
  }

  /** A proposals file's text; throws {@link IllegalArgumentException} saying what and where. */
  static List<Proposal> parse(String text) {
    var proposals = new ArrayList<Proposal>();
    var fields = new LinkedHashMap<String, String>();
    var lines = text.lines().toList();
    // the line the proposal being read starts on
    int starts = 0;
    for (int index = 0; index < lines.size(); index++) {
      var line = lines.get(index).strip();
      if (line.isEmpty() || line.startsWith("#") || line.equals("proposals:")) {
        continue;
      }
      if (line.startsWith("- ")) {
        add(proposals, fields, starts);
        fields = new LinkedHashMap<>();
        line = line.substring(2);
      }
      if (fields.isEmpty()) {
        starts = index + 1;
      }
      var field = field(line, index + 1);
      fields.putIfAbsent(field.getKey(), field.getValue());
    }
    add(proposals, fields, starts);
    return proposals;
  }

  /** A {@code key: value} line's key, and its value unquoted. */
  private static Map.Entry<String, String> field(String line, int number) {
    int colon = line.indexOf(':');
    if (colon < 0) {
      throw new IllegalArgumentException(
          "line "
              + number
              + ": can't read `"
              + line
              + "`; each line is a `key: value`, as `reason: 'why'`");
    }
    return Map.entry(
        line.substring(0, colon).strip(), unquoted(line.substring(colon + 1).strip(), number));
  }

  private static void add(List<Proposal> proposals, Map<String, String> fields, int line) {
    if (fields.isEmpty()) {
      return;
    }
    for (var key : List.of("id", "property", "reason")) {
      if (!fields.containsKey(key)) {
        throw new IllegalArgumentException(
            "line "
                + line
                + ": the proposal has no "
                + key
                + ": every proposal needs an id, a property and a reason");
      }
    }
    proposals.add(proposal(fields, line));
  }

  private static Proposal proposal(Map<String, String> fields, int line) {
    var at = Optional.ofNullable(fields.get("at")).filter(said -> !said.isEmpty());
    return new Proposal(
        fields.getOrDefault("id", ""),
        fields.getOrDefault("property", ""),
        at.map(said -> at(said, line)),
        fields.getOrDefault("code", ""),
        fields.getOrDefault("pin", ""),
        fields.getOrDefault("counterexample", ""),
        fields.getOrDefault("found", ""),
        fields.getOrDefault("when", ""),
        fields.getOrDefault("seed", ""),
        fields.getOrDefault("reason", ""));
  }

  /** {@code com/example/SortTest.java:14}: a path, and a line from 1 after the last colon. */
  private static Manifest.At at(String said, int line) {
    int colon = said.lastIndexOf(':');
    var number = colon < 0 ? "" : said.substring(colon + 1);
    if (colon > 0 && LINE.matcher(number).matches()) {
      try {
        int parsed = Integer.parseUnsignedInt(number);
        if (parsed != 0) {
          return new Manifest.At(said.substring(0, colon), parsed);
        }
      } catch (NumberFormatException e) {
        // past a line number's 32 bits: said below
      }
    }
    throw new IllegalArgumentException(
        "line "
            + line
            + ": `at: "
            + said
            + "` isn't a file and a line, as `com/example/SortTest.java:14`");
  }

  /** A YAML scalar on one line: plain, in single quotes, or in double quotes with escapes. */
  private static String unquoted(String value, int line) {
    if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
      return value.substring(1, value.length() - 1).replace("''", "'");
    }
    if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
      return unescaped(value.substring(1, value.length() - 1), line);
    }
    if (value.startsWith("'") || value.startsWith("\"")) {
      throw new IllegalArgumentException("line " + line + ": `" + value + "` has no closing quote");
    }
    return value;
  }

  private static String unescaped(String text, int line) {
    var out = new StringBuilder();
    for (int at = 0; at < text.length(); at++) {
      char character = text.charAt(at);
      if (character != '\\') {
        out.append(character);
        continue;
      }
      var escaped = at + 1 < text.length() ? String.valueOf(text.charAt(++at)) : "";
      out.append(
          switch (escaped) {
            case "n" -> "\n";
            case "r" -> "\r";
            case "t" -> "\t";
            case "\"", "\\" -> escaped;
            default ->
                throw new IllegalArgumentException(
                    "line " + line + ": `\\" + escaped + "` isn't an escape proptastic reads");
          });
    }
    return out.toString();
  }
}
