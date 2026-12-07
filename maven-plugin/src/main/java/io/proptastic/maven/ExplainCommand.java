package io.proptastic.maven;

import io.proptastic.commands.Explain;
import io.proptastic.commands.Options;
import io.proptastic.commands.Run;
import io.proptastic.commands.Text;
import java.util.List;
import java.util.Map;

/**
 * {@code proptastic:explain}: what proptastic knows of a property from its last run, {@code
 * -Dproptastic.property} and {@code -Dproptastic.outcome} naming it (decisions 57 and 102). A
 * property with no last run runs once first; otherwise no test runs.
 */
final class ExplainCommand extends Command {
  private final Explain explain;
  private final Explain.Plan plan;

  ExplainCommand(Build build) {
    super(build);
    var options = build.options("explain");
    explain =
        new Explain(
            options,
            Options.args("explain", options),
            build.said(options),
            CorpusCommand.environment(build));
    plan = explain.plan(List.of(build.module()));
    for (var each : plan.unrun()) {
      var only = "--only=" + Text.quoted(each.property().id());
      say(Explain.runsOnce(each, build.spelling().command("run", only)));
    }
  }

  @Override
  Tests tests() {
    var unrun = plan.unrun();
    return unrun.isEmpty()
        ? Tests.NONE
        : Tests.of(unrun, List.of(), Surefire.failsafe(build.project()));
  }

  @Override
  Map<String, String> variables() {
    return Map.of("PROPTASTIC_COMMANDS", build.commands());
  }

  @Override
  Run.Answer answer() {
    return explain.answer(plan, build.root());
  }
}
