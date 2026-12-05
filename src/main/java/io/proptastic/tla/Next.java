package io.proptastic.tla;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A spec's next-state relation, in the one shape proptastic can add a history variable to: actions
 * joined by {@code \/}, each perhaps under {@code \E}. Each action, written again, also records
 * itself and its arguments in {@code last}.
 */
sealed interface Next {
  /** The relation written again, each action recording itself in {@code last}. */
  String followed();

  /** The actions it's made of, by name, in the order it has them. */
  List<String> actions();

  /** Any of several: {@code A \/ B}. */
  record Or(List<Next> choices) implements Next {
    @Override
    public String followed() {
      return choices.stream().map(Next::followed).collect(Collectors.joining(" \\/ ", "(", ")"));
    }

    @Override
    public List<String> actions() {
      return choices.stream().flatMap(choice -> choice.actions().stream()).toList();
    }
  }

  /** {@code \E o \in Orders : body}: the binders as the spec wrote them. */
  record Exists(String binders, Next body) implements Next {
    @Override
    public String followed() {
      return "(\\E " + binders + " : " + body.followed() + ")";
    }

    @Override
    public List<String> actions() {
      return body.actions();
    }
  }

  /** {@code Reserve(o)}, or {@code Write}: an action, and its arguments as the spec wrote them. */
  record Action(String name, String arguments) implements Next {
    @Override
    public String followed() {
      var called = arguments.isEmpty() ? name : name + "(" + arguments + ")";
      var recorded = arguments.isEmpty() ? "" : ", " + arguments;
      return "(" + called + " /\\ last' = <<\"" + name + "\"" + recorded + ">>)";
    }

    @Override
    public List<String> actions() {
      return List.of(name);
    }
  }
}
