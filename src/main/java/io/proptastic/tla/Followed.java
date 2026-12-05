package io.proptastic.tla;

import io.proptastic.core.Plain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The module TLC checks so a stateful test can follow a spec: the spec as its author wrote it, with
 * a history variable proptastic adds. {@code last} records each step's action and arguments, {@code
 * last' = <<"Reserve", A>>}, so the state graph says which step each edge is, and a step the code
 * silently drops can't pass for one the spec didn't take. It records the past and constrains
 * nothing, so the spec allows the same behaviour of its own variables (Lamport and Merz, "Auxiliary
 * Variables in TLA+"). A spec that keeps {@code last} itself is checked as it is.
 *
 * <p>The spec's {@code Next} must be actions joined by {@code \/}, each perhaps under {@code \E}:
 * {@code \E o \in Orders : Reserve(o) \/ Execute(o)}. Any other shape is refused, saying where.
 */
public final class Followed {
  private static final Pattern MODULE = Pattern.compile("MODULE\\s+(?<name>\\w+)");

  private static final Pattern CONFIG_NAME =
      Pattern.compile("\\b(?<keyword>INIT|NEXT|SPECIFICATION)\\s+(?<name>\\w+)");

  /**
   * The names proptastic adds: to the module TLC checks, the one it dumps the graph of, and the one
   * it judges a property's steps by when there's no graph.
   */
  private static final List<String> ADDED =
      List.of(
          "last",
          "FollowedInit",
          "FollowedNext",
          "FollowedTLC",
          "FollowedStates",
          "traced",
          "TracedStates",
          "TracedLasts",
          "TracedSteps",
          "TracedInit",
          "TracedNext",
          "TracedVerdict",
          "TracedJudged");

  /**
   * The most states a graph is dumped with: about 3 MB of {@code .dot}, as much as is worth
   * committing. A spec past it has no graph, and a test follows it by TLC traces.
   */
  public static final int MOST_STATES = 10_000;

  private Followed() {}

  /**
   * The module to check and its config, whether proptastic added {@code last} to them, and the
   * actions {@code last} names, in the order {@code Next} has them: none when the spec keeps {@code
   * last} itself.
   */
  public record Written(
      String name, String module, String config, boolean added, List<String> actions) {}

  /**
   * The module and config TLC checks for {@code spec}, given the config it's checked with, which
   * names its {@code INIT} and {@code NEXT}.
   */
  public static Written of(String spec, String config) {
    var source = Tokens.uncommented(spec);
    var tokens = Tokens.of(source);
    var module = moduleName(source);
    var name = module + "Followed";
    if (declaresLast(tokens)) {
      var passing = header(name, module) + "====\n";
      return new Written(name, passing, config, false, List.of());
    }
    refuseClashes(tokens);
    var relation = new NextParser(source, definition(tokens, configured(config, "NEXT"))).parse();
    return new Written(
        name,
        added(name, module, configured(config, "INIT"), relation),
        rewritten(config),
        true,
        relation.actions().stream().distinct().toList());
  }

  /**
   * The module TLC dumps {@code followed}'s graph from, {@code <Spec>Graph}: the same states and
   * steps, and an invariant that stops TLC past {@link #MOST_STATES}, so a graph too big to commit
   * isn't explored to the end only to be thrown away.
   */
  public static Written graph(Written followed) {
    var spec = followed.name().replaceFirst("Followed$", "");
    var name = spec + "Graph";
    var module =
        Plain.format(
            ("---- MODULE %s ----\n\\* Written by proptastic: spec %s's graph, dumped only up to"
                + " %,d states.\nEXTENDS %s\n\nFollowedTLC == INSTANCE TLC\n\nFollowedStates =="
                + " FollowedTLC!TLCGet(\"distinct\") <= %d\n====\n"),
            name,
            spec,
            MOST_STATES,
            followed.name(),
            MOST_STATES);
    var config = followed.config() + "INVARIANT FollowedStates\n";
    return new Written(name, module, config, followed.added(), followed.actions());
  }

  /**
   * Writes {@code <Module>Followed.tla} and {@code .cfg} into a directory, and {@code
   * <Module>Graph}, which dumps the graph: {@code Followed models/tla/Reserve.tla
   * models/tla/Reserve.cfg build/tlc}. TLC finds the spec they extend with {@code
   * -DTLA-Library=<the spec's directory>}.
   */
  public static void main(String[] arguments) throws IOException {
    if (arguments.length != 3) {
      throw new IllegalArgumentException("usage: Followed <spec.tla> <config.cfg> <directory>");
    }
    var written =
        of(
            Files.readString(Path.of(arguments[0]), StandardCharsets.UTF_8),
            Files.readString(Path.of(arguments[1]), StandardCharsets.UTF_8));
    var directory = Files.createDirectories(Path.of(arguments[2]));
    for (var module : List.of(written, graph(written))) {
      Files.writeString(directory.resolve(module.name() + ".tla"), module.module());
      Files.writeString(directory.resolve(module.name() + ".cfg"), module.config());
    }
    System.out.println(written.name());
  }

  /** The module: the spec, {@code last}, and the init and next that record each step in it. */
  private static String added(String name, String module, String init, Next relation) {
    return header(name, module)
        + "VARIABLE last\n\n"
        + "FollowedInit == "
        + init
        + " /\\ last = <<\"Init\">>\n\n"
        + "FollowedNext == "
        + relation.followed()
        + "\n"
        + "====\n";
  }

  /** The config, its INIT and NEXT naming the module's. */
  private static String rewritten(String config) {
    return config
        .replaceFirst("\\bINIT\\s+\\w+", "INIT FollowedInit")
        .replaceFirst("\\bNEXT\\s+\\w+", "NEXT FollowedNext");
  }

  private static String header(String name, String module) {
    return "---- MODULE "
        + name
        + " ----\n"
        + "\\* Written by proptastic: spec "
        + module
        + ", as checked for a stateful test.\n"
        + "EXTENDS "
        + module
        + "\n\n";
  }

  private static String moduleName(String source) {
    var found = MODULE.matcher(source);
    if (!found.find()) {
      throw new NotFollowable("the spec has no MODULE line");
    }
    return found.group("name");
  }

  /** Whether a VARIABLE or VARIABLES declaration names {@code last}. */
  private static boolean declaresLast(List<Token> tokens) {
    for (int i = 0; i < tokens.size(); i++) {
      if ((tokens.get(i).is("VARIABLE") || tokens.get(i).is("VARIABLES"))
          && declared(tokens, i + 1).contains("last")) {
        return true;
      }
    }
    return false;
  }

  /** The names a declaration lists from token {@code from}: {@code a, b, c}. */
  private static List<String> declared(List<Token> tokens, int from) {
    var names = new java.util.ArrayList<String>();
    int index = from;
    while (index < tokens.size() && tokens.get(index).identifier()) {
      names.add(tokens.get(index).text());
      if (index + 1 == tokens.size() || !tokens.get(index + 1).is(",")) {
        break;
      }
      index += 2;
    }
    return names;
  }

  private static void refuseClashes(List<Token> tokens) {
    tokens.stream()
        .filter(token -> ADDED.contains(token.text()))
        .findFirst()
        .ifPresent(
            token -> {
              throw new NotFollowable(
                  Plain.format(
                      "the spec uses `%s` at line %d, a name proptastic adds",
                      token.text(), token.line()));
            });
  }

  /** The operator the config names after {@code keyword}: {@code INIT Init}. */
  private static String configured(String config, String keyword) {
    var found = CONFIG_NAME.matcher(Tokens.uncommented(config));
    Optional<String> named = Optional.empty();
    while (found.find()) {
      if (found.group("keyword").equals("SPECIFICATION")) {
        throw new NotFollowable(
            "the config names a SPECIFICATION: name its INIT and NEXT instead, which proptastic"
                + " can add a history variable to");
      }
      if (found.group("keyword").equals(keyword)) {
        named = Optional.of(found.group("name"));
      }
    }
    return named.orElseThrow(() -> new NotFollowable("the config names no " + keyword));
  }

  /** The tokens of {@code name}'s definition, from after its {@code ==} to the next one. */
  private static List<Token> definition(List<Token> tokens, String name) {
    for (int i = 0; i + 1 < tokens.size(); i++) {
      var token = tokens.get(i);
      if (token.is(name) && token.first() && token.column() == 0 && tokens.get(i + 1).is("==")) {
        int end = i + 2;
        while (end < tokens.size() && !startsDefinition(tokens, end)) {
          end++;
        }
        return tokens.subList(i + 2, end);
      }
    }
    throw new NotFollowable("the spec has no definition `" + name + " ==` at the start of a line");
  }

  /** Whether token {@code index} starts the next definition, or the module's end. */
  private static boolean startsDefinition(List<Token> tokens, int index) {
    var token = tokens.get(index);
    return token.first()
        && token.column() == 0
        && (token.text().startsWith("=") || token.text().startsWith("-") || token.identifier());
  }
}
