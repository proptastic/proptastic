package io.proptastic.maven;

import io.proptastic.commands.Module;
import io.proptastic.commands.Whole;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * What a goal has the build's tests run before it answers: none, every one, or those of the
 * properties and classes chosen, Surefire's with {@code test}, Failsafe's with {@code it.test}, as
 * proptastic-rs's {@code hosts/maven.rs} chooses them; and the phase that runs them.
 *
 * @param phase the phase the goal needs first: {@code test-compile}, {@code test} or {@code
 *     verify}; empty for none
 * @param run whether the tests run at all
 * @param chosen the properties chosen; none, with {@code whole} none, runs every test
 * @param whole the classes run whole beside them
 */
record Tests(String phase, boolean run, List<Module.Known> chosen, List<Whole> whole) {
  /** No test runs: the goal reads what's there. */
  static final Tests NONE = new Tests("", false, List.of(), List.of());

  /**
   * The classes Failsafe runs unless the pom says otherwise: {@code IT*}, {@code *IT}, {@code
   * *ITCase}.
   */
  private static final Pattern FAILSAFE = Pattern.compile("(IT.*|.*IT|.*ITCase)");

  /** The test classes compiled, and none run: fuzz's worker runs them itself. */
  static Tests compiled() {
    return new Tests("test-compile", false, List.of(), List.of());
  }

  /** Every test runs, Failsafe's too where the build has it, as on a first run. */
  static Tests all(boolean failsafe) {
    return new Tests(failsafe ? "verify" : "test", true, List.of(), List.of());
  }

  /** The tests of the properties {@code chosen}, and the classes {@code whole}. */
  static Tests of(List<Module.Known> chosen, List<Whole> whole, boolean failsafe) {
    var tests = new Tests("test", true, chosen, whole);
    return tests.integration(failsafe).isEmpty() ? tests : new Tests("verify", true, chosen, whole);
  }

  boolean filtered() {
    return !chosen.isEmpty() || !whole.isEmpty();
  }

  /** Surefire's {@code test}: its classes and methods, or {@code !*} for none. */
  String unit(boolean failsafe) {
    var unit = entries(failsafe, false);
    return unit.isEmpty() ? "!*" : filter(unit);
  }

  /** Failsafe's {@code it.test}, as {@link #unit}. */
  String integration(boolean failsafe) {
    var integration = entries(failsafe, true);
    return integration.isEmpty() ? "" : filter(integration);
  }

  /** The classes and methods Surefire's or, {@code integration}, Failsafe's tests run. */
  private List<String[]> entries(boolean failsafe, boolean integration) {
    var entries = new ArrayList<String[]>();
    for (var each : chosen) {
      var property = each.property();
      if (integration == integration(property.task(), property.className(), failsafe)) {
        entries.add(new String[] {property.className(), property.method()});
      }
    }
    for (var each : whole) {
      if (integration == integration(each.task(), each.className(), failsafe)) {
        entries.add(new String[] {each.className()});
      }
    }
    return entries;
  }

  /**
   * Whether {@code className}'s tests run under Failsafe: its task, as the manifest says, is {@code
   * verify} (decision 75); else, where the build has Failsafe, it's named as Failsafe's are.
   */
  private static boolean integration(Optional<String> task, String className, boolean failsafe) {
    if (task.isPresent()) {
      return task.get().equals("verify");
    }
    var simple = className.substring(className.lastIndexOf('.') + 1);
    return failsafe && FAILSAFE.matcher(simple).matches();
  }

  /**
   * The value that selects {@code tests}, each a class and a method, or a class alone to run it
   * whole: each class once, in the order first named, its methods joined by {@code +}, the classes
   * by commas: {@code com.example.A#one+two,com.example.B}.
   */
  static String filter(List<String[]> tests) {
    var classes = new LinkedHashMap<String, Optional<List<String>>>();
    for (var test : tests) {
      var methods = classes.computeIfAbsent(test[0], each -> Optional.of(new ArrayList<>()));
      if (test.length == 1) {
        classes.put(test[0], Optional.empty());
      } else if (methods.isPresent() && !methods.get().contains(test[1])) {
        methods.get().add(test[1]);
      }
    }
    var filters = new ArrayList<String>();
    classes.forEach(
        (name, methods) ->
            filters.add(
                methods
                    .filter(each -> !each.isEmpty())
                    .map(each -> name + "#" + String.join("+", each))
                    .orElse(name)));
    return String.join(",", filters);
  }
}
