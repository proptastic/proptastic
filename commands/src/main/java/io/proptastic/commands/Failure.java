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
    /** A command proptastic doesn't have. */
    UNKNOWN_COMMAND(2),
    /** An option the command doesn't have, and no command takes. */
    UNKNOWN_OPTION(2),
    /** A value the option can't take, or none where it needs one. */
    OPTION_VALUE(2),
    /** An option another command takes; the error names that command. */
    OPTION_NOT_TAKEN(2),
    /**
     * {@code --accept} or {@code --remove} without an id, or {@code --propose} without {@code
     * --reason}.
     */
    NEEDS_ID(2),
    /** More words than the command takes. */
    EXTRA_WORDS(2),
    /** A variable set to a value proptastic can't use. */
    ENVIRONMENT(2),
    /** An id that names no counterexample or proposal. */
    UNKNOWN_ID(2),
    /** The directory named isn't there. */
    NO_DIRECTORY(2),
    /** No build in the directory, or above it, that proptastic runs. */
    NO_PROJECT(2),
    /** A file proptastic couldn't read or write. */
    DISK(2),
    /** Something else in the project proptastic couldn't use. */
    OTHER(2),
    /** proptastic went wrong: a bug to report. */
    INTERNAL(4),
    /** A build of an edition whose CLI support isn't released yet. */
    EDITION_NOT_RELEASED(2),
    /** A build that doesn't depend on the edition's library, so no property in it could run. */
    NO_LIBRARY(2),
    /**
     * The directory's build files are more than one edition's, and {@code --edition} doesn't say
     * which.
     */
    WHICH_EDITION(2),
    /** A property the manifest doesn't have; the error offers one close name. */
    UNKNOWN_PROPERTY(2),
    /** No property's {@code forAll} on that line; the error names the lines that have one. */
    NO_PROPERTY_AT(2),
    /** An outcome the property's model doesn't have. */
    UNKNOWN_OUTCOME(2),
    /** The build fixes the seed, so fuzz would search one stream; the error names where. */
    FIXED_SEED(2),
    /**
     * The build's test run failed and no property failed: the build itself, or a test that isn't a
     * property.
     */
    HOST_FAILED(3),
    /** A pinned example or a saved counterexample failed before fuzz began searching. */
    FAILED_BEFORE_SEARCH(3),
    /** An input ran past its limit in fuzz's worker, which wrote it to a file the error names. */
    INPUT_HUNG(3),
    /** {@code --accept} names an id that isn't proposed. */
    NOT_PROPOSED(1),
    /**
     * {@code --remove} names a proposal or a pinned line that isn't there, or a pinned line that
     * has changed.
     */
    NOT_THERE(1),
    /**
     * The property's code doesn't match what was saved, or its chain isn't one proptastic edits;
     * the error prints the line to paste.
     */
    PIN_REFUSED(1),
    /** The pinned line didn't compile, so it was taken out again. */
    PIN_NOT_COMPILING(1),
    /** With {@code CI} set, {@code example} doesn't pin or accept: CI doesn't edit source. */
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

  /** What kind of failure it is, which decides its exit. */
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
