package io.proptastic.testing;

import io.proptastic.core.Setting;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Gives every test folders of its own for what proptastic writes and reads back: saved
 * counterexamples, events, the manifest and the corpus. When the tests shared one folder, what an
 * earlier run left there was read back, a saved counterexample replayed or a corpus entry tried
 * first, and a run against a deliberately broken copy of the code (mutastic's) left inputs that
 * failed the next run of the real code. Each test also starts from the settings the JVM started
 * with, so neither a test stopped before its {@code @AfterEach} nor a runner that changes one while
 * the tests run, as mutastic turns shrinking off for a mutant's run, changes what the next test
 * checks.
 *
 * <p>{@code junit-platform.properties} registers it for every test. A test that names its own
 * folders in its {@code @BeforeEach} still can: that runs after this.
 */
public final class OwnFolders implements BeforeEachCallback, AfterEachCallback {
  /** Where saved counterexamples, events and the manifest go: {@code PROPTASTIC_DIR}. */
  public static final String DIR = Setting.DIR.property();

  /** The corpus: {@code PROPTASTIC_CORPUS}. */
  public static final String CORPUS = Setting.CORPUS.property();

  /**
   * Every setting's system property, from the table the library reads them through. Not every
   * {@code proptastic.} property: the agent says how many probes it added in one.
   */
  private static final Set<String> SETTINGS =
      Arrays.stream(Setting.values()).map(Setting::property).collect(Collectors.toSet());

  /** What turns the corpus off, as the library reads it. */
  private static final Set<String> OFF = Set.of("off", "false", "none");

  /**
   * proptastic's system properties as the JVM was started with them, {@code -Dproptastic.…}: the
   * build's and a person's. Not as this class finds them, which may be after a runner has set its
   * own.
   */
  private static final Map<String, String> AT_START =
      startedWith(ManagementFactory.getRuntimeMXBean().getInputArguments());

  private static final ExtensionContext.Namespace FOLDERS =
      ExtensionContext.Namespace.create(OwnFolders.class);

  @Override
  public void beforeEach(ExtensionContext context) throws IOException {
    var folder = Files.createTempDirectory("proptastic-test");
    context.getStore(FOLDERS).put(context.getUniqueId(), folder);
    startFresh(folder);
  }

  @Override
  public void afterEach(ExtensionContext context) {
    asAtStart();
    var folder = context.getStore(FOLDERS).remove(context.getUniqueId(), Path.class);
    if (folder != null) {
      deleteAll(folder);
    }
  }

  /**
   * proptastic's settings as the JVM started, but its files in {@code folder}: {@code run/} for
   * saved counterexamples, events and the manifest, {@code corpus/} for the corpus, unless the
   * corpus is off.
   */
  public static void startFresh(Path folder) {
    startFresh(folder, System.getenv());
  }

  /** {@link #startFresh(Path)}, with {@code environment} in place of the process's. */
  public static void startFresh(Path folder, Map<String, String> environment) {
    asAtStart();
    System.setProperty(DIR, folder.resolve("run").toString());
    if (!corpusOff(environment)) {
      System.setProperty(CORPUS, folder.resolve("corpus").toString());
    }
  }

  /** proptastic's settings among a JVM's arguments: {@code -Dproptastic.seed=0x1} and the like. */
  public static Map<String, String> startedWith(List<String> arguments) {
    var settings = new TreeMap<String, String>();
    for (var argument : arguments) {
      if (argument.startsWith("-D")) {
        var said = argument.substring(2);
        var equals = said.indexOf('=');
        var name = equals < 0 ? said : said.substring(0, equals);
        if (SETTINGS.contains(name)) {
          settings.put(name, equals < 0 ? "" : said.substring(equals + 1));
        }
      }
    }
    return settings;
  }

  /** proptastic's system properties as the JVM was started with them. */
  public static Map<String, String> atStart() {
    return Collections.unmodifiableMap(AT_START);
  }

  /** Puts back each setting's system property as the JVM started, dropping any set since. */
  private static void asAtStart() {
    for (var name : SETTINGS) {
      var atStart = AT_START.get(name);
      if (atStart == null) {
        System.clearProperty(name);
      } else {
        System.setProperty(name, atStart);
      }
    }
  }

  /** Whether the corpus is off at the start: a system property, else the environment variable. */
  private static boolean corpusOff(Map<String, String> environment) {
    var said = AT_START.get(CORPUS);
    if (said == null || said.isBlank()) {
      said = environment.get(Setting.CORPUS.env());
    }
    return said != null && OFF.contains(said.strip().toLowerCase(Locale.ROOT));
  }

  private static void deleteAll(Path folder) {
    try (var paths = Files.walk(folder)) {
      for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(path);
      }
    } catch (IOException | UncheckedIOException e) {
      // a folder in the temporary directory that can't be deleted fails no test
    }
  }
}
