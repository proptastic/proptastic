package io.proptastic.commands;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The search when no worker can run, as proptastic-rs's {@code fuzz/rounds.rs} has it: the build
 * runs the properties as {@code run} runs them, with a fresh {@code PROPTASTIC_SEED}, {@code
 * PROPTASTIC_TRIES} past any round's reach (or {@code --tries}), each property's {@code
 * PROPTASTIC_BUDGET} its share of the round, and {@code PROPTASTIC_CORPUS_RECORD=true} unless a
 * setting says whether to record; then the events it wrote say what each property found. It isn't
 * coverage-guided, and says so on its first line, and why. A plugin's build runs one round, as long
 * as {@code --for}, or a minute without it: a task runs once in a build.
 */
public final class Rounds {
  private Rounds() {}

  /** The tries a round asks for when {@code --tries} doesn't: past any round's reach. */
  static final String UNLIMITED = "1000000000";

  /**
   * A round of the build: why it isn't coverage-guided, when it started, as the events write a
   * moment, in milliseconds, and its command, as the person would type it.
   */
  public record Round(String why, long start, String ran) {}

  /** The first line: {@code fuzz: host rounds, not …: why · seed 0x5eed}. */
  public static String first(Fuzz.Plan plan, String why) {
    return "fuzz: " + note(why) + " · seed " + plan.seedShown();
  }

  /** The second line: how many properties the round searches, and for how long. */
  public static String searching(Fuzz.Plan plan) {
    return Searching.round(plan).line();
  }

  /** The first line's words, and the report's note: {@code host rounds, not …: why}. */
  public static String note(String why) {
    return "host rounds, not coverage-guided: " + why;
  }

  /** How long the round lasts: {@code --for}, else a minute. */
  public static Duration round(Fuzz.Plan plan) {
    return plan.budget().orElse(Fuzz.SLICE);
  }

  /**
   * A round's variables: {@code commands} for the rerun lines, a seed, worker 0's first draw of the
   * plan's (decision 169), the tries, each property's share of the round unless a count alone ends
   * it, and the corpus recorded, unless a setting says whether to.
   */
  public static Map<String, String> variables(Fuzz.Plan plan, String commands) {
    var share = round(plan).dividedBy(Math.max(1, plan.chosen().size()));
    var variables = new LinkedHashMap<String, String>();
    variables.put("PROPTASTIC_COMMANDS", commands);
    variables.put("PROPTASTIC_SEED", Split.hex(Split.stream(plan.seed(), 0).nextLong()));
    variables.put("PROPTASTIC_TRIES", plan.tries().map(String::valueOf).orElse(UNLIMITED));
    if (!plan.counted()) {
      variables.put("PROPTASTIC_BUDGET", Math.max(share.toMillis(), 100) + "ms");
    }
    if (plan.records()) {
      variables.put(Fuzz.RECORD, "true");
    }
    return variables;
  }

  /**
   * What the round found, from the events its build {@code built}, which started at {@code start},
   * wrote: each property's counterexample, or the failure it already had, or a build that failed.
   */
  public static Searched read(Fuzz.Plan plan, Round round, Run.Built built) {
    var searched = new Searched();
    searched.notes.add(note(round.why()));
    searched.ran = round.ran();
    long start = round.start();
    boolean any = false;
    for (var each : plan.chosen()) {
      var property = each.property();
      var event =
          Event.read(each.module().files(), property.id())
              .filter(found -> found.startedSince(start));
      if (event.orElse(null) instanceof Event.Passed passed) {
        any = true;
        searched.tries += passed.tries();
      } else if (event.orElse(null) instanceof Event.Failed failed) {
        any = true;
        failed(searched, failed, each, plan.before());
      }
    }
    if (!any && !built.passed()) {
      searched.hostFailed = Optional.of(built.tail());
    }
    return searched;
  }

  private static void failed(
      Searched searched, Event.Failed failed, Module.Known each, Before before) {
    var property = each.property();
    searched.tries += failed.tries().orElse(0L);
    if (before.had(property.id(), failed)) {
      var said = failed.assertion().orElse("");
      searched.already.add(new Searched.Already(property.id(), Module.shown(property), said));
    } else {
      searched.found.add(new Searched.Found(property.id(), failed.id()));
    }
  }
}
