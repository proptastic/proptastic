package io.proptastic.maven;

import io.proptastic.commands.Example;
import io.proptastic.commands.Run;
import io.proptastic.commands.Text;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@code proptastic:example}: a counterexample kept as an {@code .example(…)}, as {@code proptastic
 * example} keeps it (decisions 51, 54, 55 and 102). With {@code -Dproptastic.id} it pins it before
 * the build compiles the tests, then the property's examples replay alone and the answer says how
 * it did; a build that fails or stops before that takes the line out again, and says so.
 */
final class ExampleCommand extends Command {
  private final Example example;
  private final Example.Plan plan;
  private final Optional<Example.Pinned> pinned;
  private final String ran;
  private final long start;
  private final Run.Before before = build.before();

  ExampleCommand(Build build) {
    super(build);
    var options = build.options("example");
    example = new Example(options, build.said(options), System.getenv().containsKey("CI"));
    plan = example.plan(List.of(build.module()), build.root(), build.root());
    var pending = plan.pending();
    ran =
        pending
            .map(each -> "--only=" + Text.quoted(each.known().property().id()))
            .map(only -> build.spelling().command("run", only, "--replay"))
            .orElse("");
    pinned = pending.map(each -> example.pin(plan, each));
    start = System.currentTimeMillis();
  }

  @Override
  Tests tests() {
    return plan.pending()
        .map(each -> Tests.of(List.of(each.known()), List.of(), Surefire.failsafe(build.project())))
        .orElse(Tests.NONE);
  }

  @Override
  Map<String, String> variables() {
    return Map.of("PROPTASTIC_COMMANDS", build.commands(), "PROPTASTIC_TRIES", "0");
  }

  @Override
  Run.Answer answer() {
    if (pinned.isEmpty()) {
      return example.answer(plan);
    }
    var built = build.built(before);
    return example.checked(
        plan, pinned.get(), new Example.Check(ran, start, built.passed(), built.tail()));
  }

  @Override
  String left(boolean cancelled) {
    return pinned
        .map(each ->
            example.undone(each, new Example.Check(ran, start, false, List.of())).rendered())
        .orElse("");
  }
}
