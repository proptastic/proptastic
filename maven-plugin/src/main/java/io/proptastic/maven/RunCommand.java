package io.proptastic.maven;

import io.proptastic.commands.Options;
import io.proptastic.commands.Report;
import io.proptastic.commands.Run;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * {@code proptastic:run}: the module's properties through Surefire and Failsafe, the chosen ones
 * filtered in, failures kept from stopping the build, then {@code run}'s answer from the events
 * they wrote, as the CLI gives it (decisions 50 and 102).
 */
final class RunCommand extends Command {
  private final Run run;
  private final Run.Plan plan;
  private final Report report = new Report();
  private final long began = System.currentTimeMillis();
  private final Run.Before before = build.before();

  RunCommand(Build build) {
    super(build);
    var options = build.options("run");
    run = new Run(options, Options.args("run", options), build.said(options));
    plan = run.plan(List.of(build.module()));
    report.setRan(build.spelling().command("run", Build.words(run.args())));
    report.setProject(build.project().getBasedir().getPath(), "maven");
  }

  @Override
  Tests tests() {
    boolean failsafe = Surefire.failsafe(build.project());
    return plan.first() ? Tests.all(failsafe) : Tests.of(plan.chosen(), plan.whole(), failsafe);
  }

  @Override
  Map<String, String> variables() {
    return run.variables(build.commands());
  }

  @Override
  Run.Answer answer() {
    var start = Instant.ofEpochMilli(began).truncatedTo(ChronoUnit.MILLIS).toString();
    report.setStarted(start, System.currentTimeMillis() - began);
    return run.after(plan, report, build.built(before), build.where());
  }

  @Override
  String left(boolean cancelled) {
    return cancelled ? run.stopped() : "";
  }
}
