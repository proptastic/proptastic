package io.proptastic.commands;

import io.proptastic.core.Show;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A module of the build: its directory, and proptastic's directory in its build's output, where the
 * manifest, the events and the counterexamples are ({@code PROPTASTIC_DIR}, else {@code
 * build/proptastic} under Gradle and {@code target/proptastic} under Maven), and its path in the
 * build, {@code :} for the root, as Gradle writes it, or as Maven's {@code -pl} takes it.
 */
public record Module(Path dir, Path files, String path) {
  /** The build's root module. */
  public Module(Path dir, Path files) {
    this(dir, files, ":");
  }

  /** Whether this is the build's root, as {@code explain}'s About says it. */
  public boolean root() {
    return path.equals(":") || path.isEmpty();
  }

  /** A property the manifests have, and the module whose manifest it's in. */
  public record Known(Module module, Manifest.Property property) {}

  /**
   * The properties each module's manifest has, with the module, in the modules' order; a manifest
   * it can't read is said as {@code run} says it.
   */
  public static List<Known> known(List<Module> modules) {
    var known = new ArrayList<Known>();
    for (var module : modules) {
      manifest(module)
          .ifPresent(manifest ->
              manifest.properties().forEach(property -> known.add(new Known(module, property))));
    }
    return known;
  }

  private static Optional<Manifest> manifest(Module module) {
    try {
      return Manifest.read(module.files());
    } catch (Failure failure) {
      throw Failure.Code.DISK.with(
          "couldn't read the manifest: " + failure.said().substring("couldn't read ".length()));
    }
  }

  /**
   * The name events give {@code property}: its class from the outermost, without the package, and
   * its method, {@code SortTest#sortKeepsSize}, or {@code NestedTest$Inner#keepsSize} for a class
   * nested in another (decision 180).
   */
  public static String header(Manifest.Property property) {
    var className = property.className();
    int nested = className.indexOf('$');
    int last = (nested < 0 ? className : className.substring(0, nested)).lastIndexOf('.');
    return className.substring(last + 1) + "#" + property.method();
  }

  /**
   * The name of the class {@code property} is in alone, and its method, {@code Inner#keepsSize}: as
   * proptastic named it before decision 180, which {@code --only} still takes.
   */
  public static String innermost(Manifest.Property property) {
    var className = property.className();
    int last = Math.max(className.lastIndexOf('.'), className.lastIndexOf('$'));
    return className.substring(last + 1) + "#" + property.method();
  }

  /**
   * {@code property} as people read it: its {@link #header}, then the name its framework shows,
   * quoted, when the code gives one: {@code SortTest#keepsSize ("sorting keeps every element")}.
   */
  public static String shown(Manifest.Property property) {
    return header(property)
        + property.displayName().map(shown -> " (" + Show.quoted(shown) + ")").orElse("");
  }
}
