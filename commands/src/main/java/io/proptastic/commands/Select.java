package io.proptastic.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/**
 * The properties {@code --only} and {@code --at} choose among those the manifests have, in the
 * order they're named, each once: by exact id; by its name from the outermost class, {@code
 * NestedTest$Inner#keepsSize}, the innermost class's alone, {@code Inner#keepsSize}, the method's,
 * or the name its framework shows (decision 180), when one property has it; or by the line its
 * {@code forAll} is on. A name that's no property's offers the close one with the line again, as
 * the CLI does, written as {@code spelling} writes commands.
 *
 * @param known the properties the manifests have
 * @param args the line as typed, the CLI's words: the command, then its words and options
 * @param spelling how the line again is written
 */
public record Select(List<Module.Known> known, List<String> args, Spelling spelling) {
  /** The properties {@code only} and {@code at} name; every one known when neither names any. */
  public List<Module.Known> chosen(List<String> only, List<String> at) {
    if (only.isEmpty() && at.isEmpty()) {
      return known;
    }
    if (known.isEmpty()) {
      throw noneRegistered(only, at);
    }
    var chosen = new ArrayList<Module.Known>();
    for (var name : only) {
      named(name).stream().filter(found -> !chosen.contains(found)).forEach(chosen::add);
    }
    for (var line : at) {
      atLine(line).stream().filter(found -> !chosen.contains(found)).forEach(chosen::add);
    }
    return chosen;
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
    return Failure.Code.UNKNOWN_PROPERTY.with(
        said + " The properties proptastic knows here: " + Text.listed(ids(known)) + ".");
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

  /** {@code --only} or {@code --at} before any manifest: a first run learns the properties. */
  private Failure noneRegistered(List<String> only, List<String> at) {
    var named = !only.isEmpty() ? only.get(0) : at.get(0);
    var bare = new ArrayList<String>();
    boolean skip = false;
    for (var arg : args) {
      boolean option = arg.startsWith("--only") || arg.startsWith("--at");
      if (skip || option) {
        skip = option && !arg.contains("=");
        continue;
      }
      bare.add(word(arg));
    }
    return Failure.Code.UNKNOWN_PROPERTY.with(
        "there's no property "
            + named
            + " yet: proptastic learns which tests are properties on a first run, which runs"
            + " every test. To run them all, and register them:\n"
            + written(bare));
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
