package io.proptastic.commands;

import io.proptastic.core.Plain;
import io.proptastic.tla.Followed;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * TLC, the TLA+ model checker, for the build plugins: fetched at a pinned version and checksum, and
 * run on each spec a stateful test follows to dump the state graph {@code spec(…)} reads. A spec a
 * test follows is a {@code models/tla/<M>.tla} with a {@code <M>.cfg} of its own name beside it;
 * its graph is {@code models/tla/<M>.dot}, committed beside it, unless it has more states than a
 * graph worth committing, when a test follows it by TLC traces.
 */
public final class Tlc {
  private Tlc() {}

  /** The version the plugins fetch. */
  public static final String VERSION = "1.7.4";

  /** Its {@code tla2tools.jar}'s SHA-256. */
  public static final String SHA256 =
      "936a262061c914694dfd669a543be24573c45d5aa0ff20a8b96b23d01e050e88";

  /** Where it's fetched from. */
  public static final URI RELEASE =
      URI.create(
          "https://github.com/tlaplus/tlaplus/releases/download/v" + VERSION + "/tla2tools.jar");

  /** The jar's file name, its version in it. */
  public static String jarName() {
    return "tla2tools-" + VERSION + ".jar";
  }

  /**
   * {@code jar}, fetched from {@link #RELEASE} when it isn't there, and checked against the pinned
   * checksum either way, so a jar that isn't TLC {@value #VERSION} is never run.
   */
  public static Path fetch(Path jar) throws IOException {
    if (!Files.exists(jar)) {
      download(jar);
    }
    var sha256 = sha256(Files.readAllBytes(jar));
    if (!sha256.equals(SHA256)) {
      throw new IOException(
          jar
              + "'s sha256 is "
              + sha256
              + ", not TLC "
              + VERSION
              + "'s "
              + SHA256
              + ": delete it, and it's fetched again");
    }
    return jar;
  }

  private static void download(Path jar) throws IOException {
    var parent = jar.toAbsolutePath().getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    var partial = jar.resolveSibling(jar.getFileName() + ".part");
    try (InputStream in = RELEASE.toURL().openStream()) {
      Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
    }
    Files.move(partial, jar, StandardCopyOption.REPLACE_EXISTING);
  }

  /** The specs in {@code tla} a stateful test follows: each with a config of its own name. */
  public static List<String> specs(Path tla) throws IOException {
    if (!Files.isDirectory(tla)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(tla)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(name -> name.endsWith(".cfg"))
          .map(name -> name.substring(0, name.length() - ".cfg".length()))
          .filter(module -> Files.isRegularFile(tla.resolve(module + ".tla")))
          .sorted()
          .toList();
    }
  }

  /**
   * Why spec {@code module}, as a person names its file, has no graph: more states than {@link
   * Followed#MOST_STATES}.
   */
  public static String undumped(String module) {
    return Plain.format(
        "proptastic: %s has more than %,d states, too many for a graph worth committing, so none is"
            + " written: a test follows it by TLC traces",
        module, Followed.MOST_STATES);
  }

  /** TLC to run: the {@code java} to run it with, and its {@code tla2tools.jar}. */
  public record Checker(Path java, Path jar) {
    /**
     * Dumps the state graph of spec {@code module} in {@code tla} into {@code work}: writes the
     * module {@code Followed} adds {@code last} to, then runs TLC on it with {@code -deadlock}, as
     * a test follows a spec, so a state with no step out is only the end of a run. Returns the
     * graph, {@code work/<module>.dot}; none when the spec has more than {@link
     * Followed#MOST_STATES}, where TLC stops.
     */
    public Optional<Path> dump(Path tla, String module, Path work) throws IOException {
      var followed = Files.createDirectories(work.resolve("followed"));
      var written =
          Followed.of(
              Files.readString(tla.resolve(module + ".tla"), StandardCharsets.UTF_8),
              Files.readString(tla.resolve(module + ".cfg"), StandardCharsets.UTF_8));
      var graph = Followed.graph(written);
      written(followed, written, graph);
      var printed = Processes.run(command(tla, graph.name(), work), followed);
      var dot = work.resolve(module + ".dot");
      if (printed.output().contains("Invariant FollowedStates is violated")) {
        Files.deleteIfExists(dot);
        return Optional.empty();
      }
      if (printed.exit() != 0 || !Files.exists(dot)) {
        throw new IOException(
            "TLC couldn't check "
                + module
                + ".tla (exit "
                + printed.exit()
                + "), so its graph wasn't dumped:\n"
                + printed.output().strip());
      }
      return Optional.of(dot);
    }

    private static void written(Path directory, Followed.Written... modules) throws IOException {
      for (var module : modules) {
        Files.writeString(directory.resolve(module.name() + ".tla"), module.module());
        Files.writeString(directory.resolve(module.name() + ".cfg"), module.config());
      }
    }

    private List<String> command(Path tla, String graph, Path work) {
      var command = new ArrayList<String>();
      command.add(java.toString());
      // TLC copies the standard modules it reads into the JVM's temporary directory by their own
      // names, so two runs sharing one can each read a module the other is still writing.
      command.add("-Djava.io.tmpdir=" + work.toAbsolutePath());
      command.add("-DTLA-Library=" + tla.toAbsolutePath());
      command.addAll(List.of("-cp", jar.toAbsolutePath().toString(), "tlc2.TLC"));
      command.addAll(List.of("-deadlock", "-workers", "1", "-fp", "1"));
      command.addAll(List.of("-metadir", work.resolve("states").toAbsolutePath().toString()));
      command.addAll(List.of("-config", graph + ".cfg"));
      var dumped = work.resolve(graph.replaceFirst("Graph$", "")).toAbsolutePath();
      command.addAll(List.of("-dump", "dot,actionlabels", dumped.toString()));
      command.add(graph);
      return command;
    }
  }

  /** Whether {@code committed} is the graph {@code dumped}, its lines in any order. */
  public static boolean same(Path dumped, Path committed) throws IOException {
    return Files.exists(committed) && sorted(dumped).equals(sorted(committed));
  }

  private static List<String> sorted(Path graph) throws IOException {
    return Files.readAllLines(graph, StandardCharsets.UTF_8).stream().sorted().toList();
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("every JDK has SHA-256", missing);
    }
  }
}
