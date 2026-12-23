package io.proptastic.commands;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * The properties {@code --only} and {@code --at} choose among those the manifests have, in the
 * order they're named, each once: by exact id; by its name from the outermost class, {@code
 * NestedTest$Inner#keepsSize}, the innermost class's alone, {@code Inner#keepsSize}, the method's,
 * or the name its framework shows (decision 180), when one property has it; or by the line its
 * {@code forAll} is on. A name that's no property's offers the close one with the line again, as
 * the CLI does, written as {@code spelling} writes commands.
 *
 * <p>Where no property is called what {@code --only} or {@code --skip} gives, a {@code *} in it is
 * a {@link Wildcard}, which chooses every property with an id or a name it matches. {@code --skip}
 * leaves out what it names, whatever the others chose (decision 200).
 *
 * @param known the properties the manifests have
 * @param args the line as typed, the CLI's words: the command, then its words and options
 * @param spelling how the line again is written
 */
public record Select(List<Module.Known> known, List<String> args, Spelling spelling) {
  /** The options that choose among the properties. */
  private static final List<String> CHOOSING = List.of("only", "at", "skip");

  /** Whether {@code asked} chooses among the properties at all. */
  static boolean chooses(Options asked) {
    return CHOOSING.stream().anyMatch(option -> !asked.values(option).isEmpty());
  }

  /**
   * The properties {@code asked} chooses: those its {@code only} and {@code at} name, or every one
   * known, but those its {@code skip} names.
   */
  public List<Module.Known> selected(Options asked) {
    var chosen = chosen(asked.values("only"), asked.values("at"), this::namedOrMatching);
    var skip = asked.values("skip");
    if (skip.isEmpty()) {
      return chosen;
    }
    if (known.isEmpty()) {
      throw noneRegistered(skip.get(0));
    }
    var skipped = skip.stream().flatMap(name -> namedOrMatching(name).stream()).toList();
    var left = chosen.stream().filter(each -> !skipped.contains(each)).toList();
    if (left.isEmpty()) {
      throw allSkipped(chosen, asked);
    }
    return left;
  }

  /**
   * The properties {@code only} and {@code at} name, {@code only} by name alone, never a pattern,
   * as {@code explain} takes them; every one known when neither names any.
   */
  public List<Module.Known> chosen(List<String> only, List<String> at) {
    return chosen(only, at, this::named);
  }

  private List<Module.Known> chosen(
      List<String> only, List<String> at, Function<String, List<Module.Known>> names) {
    if (only.isEmpty() && at.isEmpty()) {
      return known;
    }
    if (known.isEmpty()) {
      throw noneRegistered(only.isEmpty() ? at.get(0) : only.get(0));
    }
    var chosen = new LinkedHashSet<Module.Known>();
    only.forEach(name -> chosen.addAll(names.apply(name)));
    at.forEach(line -> chosen.addAll(atLine(line)));
    return List.copyOf(chosen);
  }

  /**
   * The properties {@code typed} names, or, when no property is called that and it has a {@code *},
   * those it matches: a display name may have a {@code *} of its own, so the name is tried first.
   */
  private List<Module.Known> namedOrMatching(String typed) {
    boolean called =
        known.stream()
            .map(Module.Known::property)
            .anyMatch(each -> each.id().equals(typed) || names(each).contains(typed));
    if (called || !Wildcard.in(typed)) {
      return named(typed);
    }
    var pattern = new Wildcard(typed);
    var matching = matching(pattern);
    if (matching.isEmpty()) {
      throw unmatched(pattern);
    }
    return matching;
  }

  /** The properties {@code pattern} matches, by id or by one of their {@link #names}. */
  private List<Module.Known> matching(Wildcard pattern) {
    return known.stream()
        .filter(each ->
            pattern.matches(each.property().id())
                || names(each.property()).stream().anyMatch(pattern::matches))
        .toList();
  }

  /**
   * No property matches {@code pattern}: the line again with a {@code *} at each end, when that
   * matches some, as a pattern is a whole name's; else the ids.
   */
  private Failure unmatched(Wildcard pattern) {
    var said = "no property matches " + pattern.pattern();
    var wider = pattern.wider();
    int wide = matching(wider).size();
    return again(pattern.pattern(), wider.pattern())
        .filter(line -> wide > 0)
        .map(line ->
            said
                + ", which has to match a whole name. "
                + wider.pattern()
                + " matches "
                + wide
                + ":\n"
                + line)
        .map(Failure.Code.UNKNOWN_PROPERTY::with)
        .orElseGet(() -> Failure.Code.UNKNOWN_PROPERTY.with(said + ". " + knownHere()));
  }

  private String knownHere() {
    return "The properties proptastic knows here: " + Text.listed(ids(known)) + ".";
  }

  /** {@code --skip} leaves out every property {@code chosen}: which, and the line without it. */
  private Failure allSkipped(List<Module.Known> chosen, Options asked) {
    var given =
        List.of("only", "at").stream()
            .filter(option -> !asked.values(option).isEmpty())
            .map(option -> "--" + option)
            .toList();
    var chose = given.isEmpty() ? "here" : String.join(" and ", given) + " chose";
    return Failure.Code.UNKNOWN_PROPERTY.with(
        "--skip leaves out every property "
            + chose
            + ", so there's none left: "
            + Text.listed(ids(chosen))
            + ". Without it:\n"
            + written(without(List.of("skip"))));
  }

  /** The properties {@code name} names: by exact id, else by one of its {@link #names}. */
  private List<Module.Known> named(String name) {
    var exact = known.stream().filter(each -> each.property().id().equals(name)).toList();
    if (!exact.isEmpty()) {
      return exact;
    }
    var called = known.stream().filter(each -> names(each.property()).contains(name)).toList();
    if (called.isEmpty()) {
      throw unknown(name);
    }
    if (called.size() > 1) {
      throw severalCalled(called, name);
    }
    return called;
  }

  private Failure unknown(String name) {
    var names = new ArrayList<String>();
    for (var each : known) {
      names.add(each.property().id());
      names.addAll(names(each.property()));
    }
    var said = "there's no property " + name + ".";
    var close = Similar.closest(name, names);
    var line = close.flatMap(instead -> again(name, instead));
    if (close.isPresent() && line.isPresent()) {
      return Failure.Code.UNKNOWN_PROPERTY.with(
          said + " There's one called " + close.get() + ".\n" + line.get());
    }
    return Failure.Code.UNKNOWN_PROPERTY.with(said + " " + knownHere());
  }

  private Failure severalCalled(List<Module.Known> several, String name) {
    var ids = ids(several);
    var said =
        name
            + " is the name of "
            + ids.size()
            + " properties: "
            + Text.listed(ids)
            + ". Name one by its id";
    return again(name, ids.get(0))
        .map(line -> Failure.Code.UNKNOWN_PROPERTY.with(said + ":\n" + line))
        .orElseGet(() -> Failure.Code.UNKNOWN_PROPERTY.with(said + "."));
  }

  /** The properties whose {@code forAll} is on the line {@code typed}, {@code PATH:LINE}. */
  private List<Module.Known> atLine(String typed) {
    var place = Place.of(typed);
    var inFile =
        known.stream()
            .filter(
                each -> each.property().at().filter(at -> place.sameFile(at.path())).isPresent())
            .toList();
    var onLine =
        inFile.stream()
            .filter(
                each -> each.property().at().filter(at -> at.line() == place.line()).isPresent())
            .toList();
    if (onLine.isEmpty()) {
      throw noPropertyAt(inFile, typed);
    }
    return onLine;
  }

  /** {@code PATH:LINE}'s path, with {@code /} between its directories, and its line. */
  private record Place(String path, long line) {
    static Place of(String typed) {
      int colon = typed.lastIndexOf(':');
      var path = colon < 0 ? typed : typed.substring(0, colon);
      long line;
      try {
        line = colon < 0 ? 0 : Integer.parseUnsignedInt(typed.substring(colon + 1));
      } catch (NumberFormatException e) {
        line = 0;
      }
      return new Place(path.replace('\\', '/'), line);
    }

    /** Whether the manifest's {@code other} is this file: one ends with the other, at a '/'. */
    boolean sameFile(String other) {
      return within(path, other) || within(other, path);
    }

    private static boolean within(String longer, String shorter) {
      return longer.equals(shorter) || longer.endsWith("/" + shorter);
    }
  }

  private Failure noPropertyAt(List<Module.Known> inFile, String typed) {
    var place = Place.of(typed);
    var lines = new TreeSet<Long>();
    inFile.forEach(each -> each.property().at().ifPresent(at -> lines.add(at.line())));
    if (lines.isEmpty()) {
      return notInFile(place);
    }
    long nearest = nearest(lines, place.line());
    var said = "no property's forAll is on line " + place.line() + " of " + place.path() + ".";
    var there =
        lines.size() == 1
            ? "There's one on line " + lines.first()
            : "There are forAll calls on lines "
                + Text.listed(lines.stream().map(String::valueOf).toList());
    int colon = typed.lastIndexOf(':');
    var instead = (colon < 0 ? typed : typed.substring(0, colon)) + ":" + nearest;
    return again(typed, instead)
        .map(line -> Failure.Code.NO_PROPERTY_AT.with(said + " " + there + ":\n" + line))
        .orElseGet(() -> Failure.Code.NO_PROPERTY_AT.with(said + " " + there + "."));
  }

  /** No {@code forAll} in the file: the files that have one. */
  private Failure notInFile(Place place) {
    var files = new TreeSet<String>(JsonOut.BY_CODE_POINT);
    known.forEach(each -> each.property().at().ifPresent(at -> files.add(at.path())));
    var had =
        files.isEmpty()
            ? "No property here says where its forAll is."
            : "The files with one: " + Text.listed(List.copyOf(files)) + ".";
    return Failure.Code.NO_PROPERTY_AT.with(
        "no property's forAll is in " + place.path() + ". " + had);
  }

  /** The line nearest {@code line}, the first of two as near. */
  private static long nearest(TreeSet<Long> lines, long line) {
    long nearest = lines.first();
    for (var had : lines) {
      if (Math.abs(had - line) < Math.abs(nearest - line)) {
        nearest = had;
      }
    }
    return nearest;
  }

  /** A property {@code named} before any manifest: a first run learns the properties. */
  private Failure noneRegistered(String named) {
    return Failure.Code.UNKNOWN_PROPERTY.with(
        "there's no property "
            + named
            + " yet: proptastic learns which tests are properties on a first run, which runs"
            + " every test. To run them all, and register them:\n"
            + written(without(CHOOSING)));
  }

  /** The line's words without {@code options}, each of which takes a value. */
  private List<String> without(List<String> options) {
    var words = new ArrayList<String>();
    boolean value = false;
    for (var arg : args) {
      boolean bare = options.stream().anyMatch(name -> arg.equals("--" + name));
      boolean joined = options.stream().anyMatch(name -> arg.startsWith("--" + name + "="));
      if (!value && !bare && !joined) {
        words.add(word(arg));
      }
      value = !value && bare;
    }
    return words;
  }

  /**
   * The line again, the word {@code typed} given as {@code instead}, either a word of its own or
   * after an option's {@code =}; none when it isn't there.
   */
  Optional<String> again(String typed, String instead) {
    int at = position(typed);
    if (at < 0) {
      return Optional.empty();
    }
    var words = new ArrayList<String>();
    for (int index = 0; index < args.size(); index++) {
      var arg = args.get(index);
      int equals = arg.indexOf('=');
      if (index != at) {
        words.add(word(arg));
      } else if (equals >= 0 && !arg.equals(typed)) {
        words.add(arg.substring(0, equals) + "=" + Text.quoted(instead));
      } else {
        words.add(Text.quoted(instead));
      }
    }
    return Optional.of(written(words));
  }

  /** Where {@code typed} is in the line, a word or an option's value; -1 when it isn't. */
  private int position(String typed) {
    for (int index = 0; index < args.size(); index++) {
      var arg = args.get(index);
      int equals = arg.indexOf('=');
      if (arg.equals(typed) || (equals >= 0 && arg.substring(equals + 1).equals(typed))) {
        return index;
      }
    }
    return -1;
  }

  /** {@code words}, the command first, as a line set in by two spaces. */
  private String written(List<String> words) {
    if (spelling.style() == Spelling.Style.CLI || words.isEmpty()) {
      return "  " + spelling.prefix() + " " + String.join(" ", words);
    }
    var options = words.subList(1, words.size()).toArray(String[]::new);
    return "  " + spelling.command(words.get(0), options);
  }

  /** {@code arg} as a shell reads it: an option's value quoted after its {@code =}. */
  private static String word(String arg) {
    int equals = arg.indexOf('=');
    if (equals >= 0 && arg.startsWith("--")) {
      return arg.substring(0, equals) + "=" + Text.quoted(arg.substring(equals + 1));
    }
    return Text.quoted(arg);
  }

  /**
   * The names {@code --only} and {@code explain} take for {@code property} besides its id: from its
   * outermost class, its innermost class's alone, its method's, and the name its framework shows.
   */
  private static List<String> names(Manifest.Property property) {
    var names = new ArrayList<String>();
    names.add(Module.header(property));
    names.add(Module.innermost(property));
    names.add(property.method());
    property.displayName().ifPresent(names::add);
    return names;
  }

  private static List<String> ids(List<Module.Known> known) {
    return known.stream().map(each -> each.property().id()).toList();
  }
}
