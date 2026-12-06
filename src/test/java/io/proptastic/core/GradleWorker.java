package io.proptastic.core;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Runs a test's code in a Gradle test worker, as {@link Host} knows one: with the system properties
 * Gradle starts its worker with, so a test of what proptastic says under Gradle says it under any
 * runner, an IDE's or mutastic's worker, not only under this build's own {@code test}. Each
 * property is put back as it was once the code has run.
 */
public final class GradleWorker {
  /** Set in every Gradle test worker, to the worker's number. */
  static final String WORKER = "org.gradle.test.worker";

  /** The worker's work directory, {@code build/tmp/<task>/work}, which names its task. */
  static final String WORK_DIRECTORY = "org.gradle.internal.worker.tmpdir";

  private GradleWorker() {}

  /**
   * Runs {@code code} as a worker of {@code task}, {@code test} or {@code docsTest}, in this
   * project's directory, would run it.
   */
  public static void run(String task, Runnable code) {
    var before = new LinkedHashMap<String, Optional<String>>();
    set(before, WORKER, "1");
    set(before, WORK_DIRECTORY, Path.of("build", "tmp", task, "work").toAbsolutePath().toString());
    try {
      code.run();
    } finally {
      putBack(before);
    }
  }

  /** Sets {@code property}, keeping in {@code before} what it was: none where it wasn't set. */
  private static void set(Map<String, Optional<String>> before, String property, String value) {
    before.put(property, Optional.ofNullable(System.getProperty(property)));
    System.setProperty(property, value);
  }

  private static void putBack(Map<String, Optional<String>> before) {
    before.forEach(
        (property, value) ->
            value.ifPresentOrElse(
                was -> System.setProperty(property, was), () -> System.clearProperty(property)));
  }
}
