package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Stops an input that runs past its limit, and names one a crash ends: either way the input is
 * written to {@code fuzz/hang-<hash>} or {@code fuzz/crash-<hash>} under the proptastic directory,
 * its choices in the corpus's text form, so it can be run again (decision 70). A hang ends the
 * worker with status 3.
 */
final class Watchdog {
  static final int HUNG = 3;

  private Watchdog() {}

  /** Watches the running input from a daemon thread; writes a crash's input on the way out. */
  static void start(Path dir, long limitMillis) {
    var watcher = new Thread(() -> watch(dir, limitMillis), "proptastic-fuzz-watchdog");
    watcher.setDaemon(true);
    watcher.start();
    Runtime.getRuntime()
        .addShutdownHook(
            new Thread(
                () ->
                    Fuzzing.running()
                        .ifPresent(running -> write(dir, "crash", running.drawn().text()))));
  }

  private static void watch(Path dir, long limitMillis) {
    while (true) {
      try {
        Thread.sleep(Math.max(10, limitMillis / 10));
      } catch (InterruptedException stopped) {
        return;
      }
      var running = Fuzzing.running();
      if (running.isPresent()
          && System.nanoTime() - running.get().sinceNanos() > limitMillis * 1_000_000L) {
        write(dir, "hang", running.get().drawn().text());
        Runtime.getRuntime().halt(HUNG);
      }
    }
  }

  /** Writes {@code choices} as {@code fuzz/<kind>-<hash>}, the hash its own SHA-256's first 8. */
  static Path write(Path dir, String kind, String choices) {
    var file = dir.resolve("fuzz").resolve(kind + "-" + hash(choices));
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(file, choices + "\n");
    } catch (IOException e) {
      System.err.println("proptastic-fuzz: couldn't write " + file + ": " + e.getMessage());
    }
    return file;
  }

  private static String hash(String text) {
    try {
      var digest =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 4);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
