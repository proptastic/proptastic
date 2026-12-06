package formats;

import java.util.List;

/** A checkout's one rule here: it never writes into `.git`, a name it compares exactly. */
final class Checkout {
  private Checkout() {}

  static boolean accepts(String path) {
    return !List.of(path.split("/", -1)).contains(".git");
  }
}
