package io.proptastic;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Which version of a model a property followed, so a pass or a failure says what it was about: the
 * version its author gave, else {@code sha256:} and the first 8 hex digits of a hash of its
 * sources, which changes whenever they do.
 */
final class ModelVersion {
  /**
   * {@code version = "0.1.0"}, the package's when it comes before a lakefile.toml's first table.
   */
  private static final Pattern LAKE_TOML =
      Pattern.compile("^version\\s*=\\s*\"(?<version>[^\"]+)\"", Pattern.MULTILINE);

  /** Where a lakefile.toml's first table starts: what comes before it is the package's. */
  private static final Pattern TABLE = Pattern.compile("^\\[", Pattern.MULTILINE);

  /** {@code version := v!"0.1.0"} in a lakefile.lean. */
  private static final Pattern LAKE_LEAN =
      Pattern.compile("\\bversion\\s*:=\\s*v!\"(?<version>[^\"]+)\"");

  /** {@code \* version: 1.2.0}, a comment line in a TLA+ module. */
  private static final Pattern TLA_COMMENT =
      Pattern.compile("^\\\\\\* version: (?<version>\\S+)\\s*$", Pattern.MULTILINE);

  /** {@code EXTENDS Desk, Naturals}: the modules a module builds on. */
  private static final Pattern EXTENDS =
      Pattern.compile("^EXTENDS\\s+(?<modules>[\\w\\s,]+?)\\s*$", Pattern.MULTILINE);

  /** A module name in an {@code EXTENDS} list. */
  private static final Pattern MODULE = Pattern.compile("(?<module>\\w+)");

  private static final int SHOWN_DIGITS = 8;

  private ModelVersion() {}

  /**
   * A Lake project's version: its package's {@code version}, else a hash of its Lean sources, its
   * lakefile, toolchain and manifest. Empty when there's no project there to read.
   */
  static Optional<String> lake(Path project) {
    var toml = project.resolve("lakefile.toml");
    var lean = project.resolve("lakefile.lean");
    var given =
        Files.exists(toml)
            ? found(LAKE_TOML, TABLE.split(read(toml), 2)[0])
            : Files.exists(lean) ? found(LAKE_LEAN, read(lean)) : Optional.<String>empty();
    if (given.isPresent() || (!Files.exists(toml) && !Files.exists(lean))) {
      return given;
    }
    return Optional.of(hash(project, leanSources(project)));
  }

  /**
   * A TLA+ spec's version: the {@code \* version:} comment in {@code <name>.tla} beside its graph,
   * else a hash of that module, the modules beside it that it extends, and its {@code <name>.cfg}.
   * With no module beside the graph, the graph's own hash, said to be the graph's.
   */
  static String tla(String name, Path graph) {
    var directory =
        Objects.requireNonNull(graph.toAbsolutePath().getParent(), "a file's directory");
    var module = directory.resolve(name + ".tla");
    if (!Files.exists(module)) {
      return "graph " + hash(directory, List.of(graph.toAbsolutePath()));
    }
    var given = found(TLA_COMMENT, read(module));
    if (given.isPresent()) {
      return given.get();
    }
    var sources = new ArrayList<>(modules(directory, name, new LinkedHashSet<>()));
    var config = directory.resolve(name + ".cfg");
    if (Files.exists(config)) {
      sources.add(config);
    }
    return hash(directory, sources);
  }

  /** The module and, depth first, each it extends that's in the same directory. */
  private static Set<Path> modules(Path directory, String name, Set<Path> found) {
    var module = directory.resolve(name + ".tla");
    if (!Files.exists(module) || !found.add(module)) {
      return found;
    }
    var extended = EXTENDS.matcher(read(module));
    if (extended.find()) {
      var others = MODULE.matcher(extended.group("modules"));
      while (others.find()) {
        modules(directory, others.group("module"), found);
      }
    }
    return found;
  }

  private static List<Path> leanSources(Path project) {
    var names = Set.of("lakefile.toml", "lakefile.lean", "lean-toolchain", "lake-manifest.json");
    try (Stream<Path> paths = Files.walk(project)) {
      return paths
          .filter(path -> !project.relativize(path).toString().startsWith(".lake"))
          .filter(
              path ->
                  path.toString().endsWith(".lean")
                      || names.contains(path.getFileName().toString()))
          .filter(Files::isRegularFile)
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** {@code sha256:954f65bb}: each file's path from {@code root} and its bytes, in path order. */
  private static String hash(Path root, List<Path> files) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      var sorted =
          files.stream().sorted(Comparator.comparing((Path file) -> relative(root, file))).toList();
      for (var file : sorted) {
        digest.update(relative(root, file).getBytes(StandardCharsets.UTF_8));
        digest.update(Files.readAllBytes(file));
      }
      var hex = HexFormat.of().formatHex(digest.digest());
      return "sha256:" + hex.substring(0, SHOWN_DIGITS);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("every JDK has SHA-256", e);
    }
  }

  /** A path from {@code root}, with forward slashes on every system, so the hash is the same. */
  private static String relative(Path root, Path file) {
    return root.toAbsolutePath().relativize(file.toAbsolutePath()).toString().replace('\\', '/');
  }

  private static Optional<String> found(Pattern pattern, String text) {
    var matcher = pattern.matcher(text);
    return matcher.find() ? Optional.of(matcher.group("version")) : Optional.empty();
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
