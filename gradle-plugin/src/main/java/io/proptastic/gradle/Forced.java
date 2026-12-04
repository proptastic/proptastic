package io.proptastic.gradle;

import io.proptastic.commands.Run;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.gradle.api.Project;
import org.gradle.api.tasks.testing.Test;

/**
 * The test tasks {@code proptasticRun} runs, set up as the CLI's command would run them: every one
 * on a first run, else those that ran the properties chosen, each with a filter for each; forced to
 * run, as a setting changed is all that may have; a failure kept from stopping the build, as the
 * summary says it; and the variables asked for.
 */
final class Forced {
  private Forced() {}

  /** The test task a property runs under when the manifest doesn't say. */
  static final String TASK = "test";

  static List<Test> tests(Project project, Run.Plan plan, Map<String, String> variables) {
    var filters = filters(plan);
    var forced = new java.util.ArrayList<Test>();
    for (var test : project.getTasks().withType(Test.class)) {
      if (!plan.first() && !filters.containsKey(test.getName())) {
        test.onlyIf("proptasticRun chose no property it runs", task -> false);
        continue;
      }
      test.setIgnoreFailures(true);
      test.getOutputs().upToDateWhen(task -> false);
      test.getExtensions().getExtraProperties().set(ProptasticPlugin.RUN, Map.copyOf(variables));
      if (!plan.first()) {
        test.getFilter().setFailOnNoMatchingTests(false);
        filters
            .getOrDefault(test.getName(), new LinkedHashSet<>())
            .forEach(filter -> test.getFilter().includeTestsMatching(filter));
      }
      forced.add(test);
    }
    return forced;
  }

  /** No test task runs: the command reads what's there, {@code why}. */
  static void none(Project project, String why) {
    project.getTasks().withType(Test.class).configureEach(test -> test.onlyIf(why, task -> false));
  }

  /** Each test task's filters, {@code com.example.SortTest.sortKeepsSize}, by the task's name. */
  private static Map<String, Set<String>> filters(Run.Plan plan) {
    var filters = new LinkedHashMap<String, Set<String>>();
    for (var each : plan.chosen()) {
      var property = each.property();
      filters
          .computeIfAbsent(property.task().orElse(TASK), task -> new LinkedHashSet<>())
          .add(property.className() + "." + property.method());
    }
    for (var whole : plan.whole()) {
      filters
          .computeIfAbsent(whole.task().orElse(TASK), task -> new LinkedHashSet<>())
          .add(whole.className());
    }
    return filters;
  }

  /** Whether the tests that ran all passed, from their JUnit XML, and the ones that didn't. */
  static Run.Built built(List<Test> tests) {
    var failing = new ArrayList<String>();
    for (var test : tests) {
      var dir = test.getReports().getJunitXml().getOutputLocation().get().getAsFile().toPath();
      if (!Files.isDirectory(dir)) {
        continue;
      }
      try (Stream<Path> files = Files.list(dir)) {
        for (var file : files.filter(path -> path.toString().endsWith(".xml")).sorted().toList()) {
          var text = Files.readString(file, StandardCharsets.UTF_8);
          if (text.contains("<failure") || text.contains("<error")) {
            failing.add(file.getFileName().toString());
          }
        }
      } catch (IOException e) {
        failing.add(dir.toString());
      }
    }
    return new Run.Built(
        failing.isEmpty(), "Its tests failed", failing.stream().limit(10).toList());
  }
}
