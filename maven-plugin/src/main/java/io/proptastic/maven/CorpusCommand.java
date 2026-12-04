package io.proptastic.maven;

import io.proptastic.commands.Corpus;
import io.proptastic.commands.Module;
import io.proptastic.commands.Options;
import io.proptastic.commands.Run;
import io.proptastic.commands.Text;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code proptastic:corpus}: the inputs kept, shown, merged or pruned as {@code proptastic corpus}
 * does (decisions 58 and 102). A prune of stale entries runs their properties first, with no tries
 * and {@code PROPTASTIC_CORPUS_REKEY=true}, so the library re-keys those that still decode.
 */
final class CorpusCommand extends Command {
  private final Corpus corpus;
  private final Corpus.Plan plan;
  private final List<Module.Known> stale;

  CorpusCommand(Build build) {
    super(build);
    var options = build.options("corpus");
    var environment = environment(build);
    corpus =
        new Corpus(
            options,
            Options.args("corpus", options),
            build.said(options),
            environment,
            build.root());
    plan = corpus.plan(List.of(build.module()));
    stale = options.flag("prune") ? plan.stale() : List.of();
    if (!stale.isEmpty()) {
      var only = stale.stream().map(each -> "--only=" + Text.quoted(each.property().id()));
      say(Corpus.rekeying(build.spelling().command("run", only.toArray(String[]::new))));
    }
  }

  /**
   * The variables the tests would have: the build's own {@code PROPTASTIC_*}, then the settings.
   */
  private static Map<String, String> environment(Build build) {
    var environment = new HashMap<String, String>();
    System.getenv()
        .forEach(
            (name, value) -> {
              if (name.startsWith("PROPTASTIC_")) {
                environment.put(name, value);
              }
            });
    environment.putAll(build.settings());
    return environment;
  }

  @Override
  Tests tests() {
    return stale.isEmpty()
        ? Tests.NONE
        : Tests.of(stale, List.of(), Surefire.failsafe(build.project()));
  }

  @Override
  Map<String, String> variables() {
    return Map.of(
        "PROPTASTIC_COMMANDS", build.commands(),
        "PROPTASTIC_TRIES", "0",
        "PROPTASTIC_CORPUS_REKEY", "true");
  }

  @Override
  Run.Answer answer() {
    return corpus.answer(plan, build.root());
  }
}
