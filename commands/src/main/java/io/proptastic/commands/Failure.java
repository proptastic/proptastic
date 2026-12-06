package io.proptastic.commands;

import java.util.Locale;

/**
 * Why a command couldn't do what it was asked: a code from the contract's {@code errors}, the words
 * a person reads after {@code proptastic: }, and the exit the code has, as the CLI raises them.
 */
public final class Failure extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** The kinds of failure, the contract's {@code errors} in its order, each with its exit. */
  public enum Code {
    UNKNOWN_COMMAND(2),
    UNKNOWN_OPTION(2),
    OPTION_VALUE(2),
    OPTION_NOT_TAKEN(2),
    NEEDS_ID(2),
    EXTRA_WORDS(2),
    ENVIRONMENT(2),
    UNKNOWN_ID(2),
    NO_DIRECTORY(2),
    NO_PROJECT(2),
    DISK(2),
    OTHER(2),
    INTERNAL(4),
    EDITION_NOT_RELEASED(2),
    NO_LIBRARY(2),
    WHICH_EDITION(2),
    UNKNOWN_PROPERTY(2),
    NO_PROPERTY_AT(2),
    UNKNOWN_OUTCOME(2),
    FIXED_SEED(2),
    HOST_FAILED(3),
    FAILED_BEFORE_SEARCH(3),
    INPUT_HUNG(3),
    NOT_PROPOSED(1),
    NOT_THERE(1),
    PIN_REFUSED(1),
    PIN_NOT_COMPILING(1),
    CI_REFUSED(1);

    private final int exit;

    Code(int exit) {
      this.exit = exit;
    }

    /** As the errors page and the events write it: {@code no-project}. */
    public String spelled() {
      return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** The status a failure with this code exits with. */
    public int exit() {
      return exit;
    }

    /** A failure of this kind, saying {@code said}. */
    public Failure with(String said) {
      return new Failure(this, said);
    }
  }

  private final Code code;

  private Failure(Code code, String said) {
    super(said);
    this.code = code;
  }

  public Code code() {
    return code;
  }

  /** The words a person reads, after {@code proptastic: }. */
  public String said() {
    return String.valueOf(getMessage());
  }

  /** What a person reads on stderr: {@code proptastic: } and the words, a line break after. */
  public String rendered() {
    return "proptastic: " + said() + "\n";
  }

  /**
   * The {@code run-failed} event, the last line under {@code --format=agent} or {@code jsonl}, as
   * the CLI writes it: each command the words end in, with whether it runs as it is.
   */
  public String event() {
    return JsonOut.write(
        JsonOut.object(
            "schema",
            io.proptastic.core.Events.SCHEMA,
            "reason",
            "run-failed",
            "code",
            code.spelled(),
            "message",
            said().split("\n", 2)[0],
            "help",
            help(),
            "exitCode",
            code.exit(),
            "rendered",
            rendered(),
            "edition",
            "java"));
  }

  /** Each command the words end in, with whether it runs as it is. */
  private java.util.List<Object> help() {
    var help = new java.util.ArrayList<Object>();
    for (var line : said().split("\n", -1)) {
      if (!line.startsWith("   ") && COMMANDS.matcher(line).lookingAt()) {
        var command = line.substring(2);
        help.add(JsonOut.object("command", command, "applicability", applicability(command)));
      }
    }
    return help;
  }

  /** The tools a command the words end in starts with. */
  private static final java.util.regex.Pattern COMMANDS =
      java.util.regex.Pattern.compile("  (proptastic |\\./gradlew |gradle |\\./mvnw |mvn )");

  /** {@code exact}, {@code placeholders} when it has some, or {@code maybe} when it's a guess. */
  private String applicability(String command) {
    if (command.contains("<") || command.contains("…")) {
      return "placeholders";
    }
    var lead = "There's one called ";
    int at = said().indexOf(lead);
    if (at >= 0) {
      var name = said().substring(at + lead.length()).split("[., \n]", 2)[0];
      for (var word : command.split(" ", -1)) {
        if (word.equals(name) || word.startsWith(name + "=") || word.endsWith("=" + name)) {
          return "maybe";
        }
      }
    }
    return "exact";
  }

  /** A file that's there and can't be read as what it should be, as every command says it. */
  static Failure unreadable(Object file, String problem) {
    return Code.DISK.with("couldn't read " + file + ": " + problem);
  }
}
