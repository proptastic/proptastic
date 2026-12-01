package desk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Every state TLC reached and every step between them, read from its {@code -dump dot,actionlabels}
 * file: each state by the label TLC gives it, {@code /\ pending = <<>>\n/\ balance = (alice :> 0 @@
 * bob :> 0)}, and each step by its action's name.
 */
final class StateGraph {
  private static final Pattern NODE =
      Pattern.compile("^(?<id>-?\\d+) \\[label=\"(?<label>(?:[^\"\\\\]|\\\\.)*)\".*$");
  private static final Pattern EDGE =
      Pattern.compile("^(?<from>-?\\d+) -> (?<to>-?\\d+) \\[label=\"(?<action>\\w+)\".*$");

  private final Map<String, String> byLabel = new HashMap<>();
  private final Map<String, String> labels = new HashMap<>();
  private final Map<String, Set<String>> next = new HashMap<>();
  private int edges;

  static StateGraph read(Path dot) throws IOException {
    var graph = new StateGraph();
    for (var line : Files.readAllLines(dot)) {
      var edge = EDGE.matcher(line);
      if (edge.matches()) {
        var key = edge.group("from") + " " + edge.group("action");
        graph.next.computeIfAbsent(key, any -> new HashSet<>()).add(edge.group("to"));
        graph.edges++;
        continue;
      }
      var node = NODE.matcher(line);
      if (node.matches()) {
        var label = unescaped(node.group("label"));
        graph.byLabel.put(label, node.group("id"));
        graph.labels.put(node.group("id"), label);
      }
    }
    return graph;
  }

  /** TLC's escapes in a label, {@code \\} and {@code \n}, read back. */
  private static String unescaped(String label) {
    return label.replace("\\\\", "\u0000")
        .replace("\\n", "\n")
        .replace("\\\"", "\"")
        .replace("\u0000", "\\");
  }

  /** The state TLC labels {@code label}, if it reached it. */
  Optional<String> state(String label) {
    return Optional.ofNullable(byLabel.get(label));
  }

  /** The states {@code action} leads to from {@code state}. */
  Set<String> next(String state, String action) {
    return next.getOrDefault(state + " " + action, Set.of());
  }

  /** A state's label. */
  String label(String state) {
    return labels.getOrDefault(state, "?");
  }

  int states() {
    return labels.size();
  }

  int edges() {
    return edges;
  }
}
