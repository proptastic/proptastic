package howsure;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * Runs code with a variable set in this process's environment, as a shell's {@code NAME=value
 * ./gradlew test} sets it for the build's tests. A page's run that sets its tries that way keeps
 * them on its rerun line, which a system property, as a build file gives one, doesn't (decision
 * 142), so the run a page shows sets the variable, not the property.
 */
final class Environment {
  private Environment() {}

  /** Runs {@code run} with {@code name} set to {@code value}, then puts back what was there. */
  static void with(String name, String value, Runnable run) {
    var variables = writable();
    var before = variables.put(name, value);
    try {
      run.run();
    } finally {
      if (before == null) {
        variables.remove(name);
      } else {
        variables.put(name, before);
      }
    }
  }

  /**
   * The map behind {@link System#getenv()}'s read-only view. The JDK has no way to set a variable
   * in a running process, so this reaches past the view: docsTest opens java.util to it.
   */
  // The view's map holds String keys and values: it's the map System.getenv() reads.
  @SuppressWarnings("unchecked")
  private static Map<String, String> writable() {
    var view = System.getenv();
    try {
      Field backing = view.getClass().getDeclaredField("m");
      backing.setAccessible(true);
      return (Map<String, String>) backing.get(view);
    } catch (ReflectiveOperationException unreachable) {
      throw new IllegalStateException(
          "can't set a variable in this JVM's environment", unreachable);
    }
  }
}
