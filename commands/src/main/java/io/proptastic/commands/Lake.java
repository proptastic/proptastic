package io.proptastic.commands;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Lean's Lake, for the build plugins: {@code lake build} in the Lake project where models go,
 * {@code models/lean}, which checks its proofs and builds the programs {@code lean(…)} runs
 * (decision 36). A stamp of the sources' hash beside the build skips it when they haven't changed,
 * so a build whose {@code .lake} was restored from a cache needs no Lean.
 */
public final class Lake {
  private Lake() {}

  /** The files a Lake project's build depends on. */
  private static final List<String> FILES =
      List.of("lakefile.toml", "lakefile.lean", "lean-toolchain", "lake-manifest.json");

  /** What building said: whether it ran, and what Lake printed. */
  public record Built(boolean ran, String output) {}

  /** Whether {@code project} is a Lake project: a lakefile in it. */
  public static boolean project(Path project) {
    return Files.isRegularFile(project.resolve("lakefile.toml"))
        || Files.isRegularFile(project.resolve("lakefile.lean"));
  }

  /**
   * Lake as elan installs it: on the {@code PATH} of {@code environment}, else in {@code
   * $ELAN_HOME/bin}, else {@code ~/.elan/bin}.
   */
  public static Optional<Path> find(Map<String, String> environment, Path home) {
    var places = new ArrayList<Path>();
    for (var entry : environment.getOrDefault("PATH", "").split(File.pathSeparator, -1)) {
      if (!entry.isEmpty()) {
        places.add(Path.of(entry));
      }
    }
    var elan = environment.get("ELAN_HOME");
    places.add(elan == null || elan.isEmpty() ? home.resolve(".elan/bin") : Path.of(elan, "bin"));
    return places.stream()
        .map(place -> place.resolve("lake"))
        .filter(Files::isExecutable)
        .findFirst();
  }

  /** Why the models weren't built when there's no Lake, and what a property following one does. */
  public static String missing(Path project) {
    return "proptastic: Lean's lake isn't installed, so the Lean models in "
        + project
        + " weren't built: install elan (https://lean-lang.org/install), which installs the Lean"
        + " its lean-toolchain names. A property that follows one fails until it's built.";
  }

  /** The sources the build reads, each by its path in {@code project}. */
  public static List<Path> sources(Path project) throws IOException {
    try (Stream<Path> walk = Files.walk(project)) {
      return walk.filter(Files::isRegularFile)
          .filter(file -> !project.relativize(file).startsWith(".lake"))
          .filter(
              file ->
                  file.toString().endsWith(".lean")
                      || FILES.contains(file.getFileName().toString()))
          .sorted()
          .toList();
    }
  }

  /**
   * Runs {@code lake build} in {@code project}, unless the stamp says it built these sources and
   * the programs are there; a failing build is an {@link IOException} with what Lake printed.
   */
  public static Built build(Path lake, Path project) throws IOException {
    var stamp = project.resolve(".lake/build/sources.sha256");
    var hash = hash(project);
    if (Files.exists(stamp)
        && Files.readString(stamp, StandardCharsets.UTF_8).equals(hash)
        && programs(project)) {
      return new Built(false, "");
    }
    var printed = Processes.run(List.of(lake.toString(), "build"), project);
    if (printed.exit() != 0) {
      throw new IOException(
          "lake build failed in "
              + project
              + " (exit "
              + printed.exit()
              + "):\n"
              + printed.output().strip());
    }
    Files.createDirectories(stamp.getParent());
    Files.writeString(stamp, hash, StandardCharsets.UTF_8);
    return new Built(true, printed.output());
  }

  private static boolean programs(Path project) throws IOException {
    var bin = project.resolve(".lake/build/bin");
    if (!Files.isDirectory(bin)) {
      return false;
    }
    try (Stream<Path> built = Files.list(bin)) {
      return built.findAny().isPresent();
    }
  }

  private static String hash(Path project) throws IOException {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      for (var source : sources(project)) {
        digest.update(
            project
                .relativize(source)
                .toString()
                .replace('\\', '/')
                .getBytes(StandardCharsets.UTF_8));
        digest.update(Files.readAllBytes(source));
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("every JDK has SHA-256", missing);
    }
  }
}
