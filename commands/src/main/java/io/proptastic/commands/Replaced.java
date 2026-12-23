package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A property another has taken the place of: its test renamed, so the manifest, which keeps a line
 * until it's deleted, still has it, and its last event is from before the rename. {@code explain}
 * says it didn't run, as {@code run} does, rather than show that event as how it last went; as
 * proptastic-rs's {@code explain/replaced.rs} tells it.
 */
final class Replaced {
  private Replaced() {}

  /**
   * The property at {@code each}'s place whose last run started after {@code last}, {@code each}'s
   * last event, when {@code each}'s test is named nowhere in {@code source}, its file. Both are
   * asked, as a helper that calls {@code forAll} puts the tests that call it at one place, each
   * still named in the source.
   */
  static Optional<Manifest.Property> by(
      List<Module.Known> known, Module.Known each, Optional<Event> last, Optional<Path> source) {
    var at = each.property().at();
    var since = started(last);
    if (at.isEmpty() || since.isEmpty() || source.isEmpty() || named(each, source.get())) {
      return Optional.empty();
    }
    var files = each.module().files();
    return known.stream()
        .filter(other -> other.module().files().equals(files) && other.property().at().equals(at))
        .map(Module.Known::property)
        .filter(other ->
            started(Event.read(files, other.id())).filter(then -> then > since.get()).isPresent())
        .findFirst();
  }

  private static Optional<Long> started(Optional<Event> event) {
    return event.flatMap(Event::stamp).flatMap(Event.Stamp::startedAt);
  }

  /** Whether the test's name is in {@code source}, or it can't be read to tell. */
  private static boolean named(Module.Known known, Path source) {
    try {
      return namedIn(Files.readString(source, StandardCharsets.UTF_8), known.property().method());
    } catch (IOException unreadable) {
      return true;
    }
  }

  /** Whether {@code text} has {@code name} as a word of code, not within a longer one. */
  static boolean namedIn(String text, String name) {
    return Pattern.compile(
            "(?<![\\p{IsAlphabetic}\\p{IsDigit}_$])"
                + Pattern.quote(name)
                + "(?![\\p{IsAlphabetic}\\p{IsDigit}_$])")
        .matcher(text)
        .find();
  }
}
