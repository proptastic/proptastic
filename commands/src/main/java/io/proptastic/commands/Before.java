package io.proptastic.commands;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What each property chosen had before a search, to tell a find from a failure it already had, as
 * proptastic-rs's {@code fuzz/already.rs} tells them: a pinned example, a saved counterexample, or
 * an entry of the property's corpus, where the last search put its find. On a fresh machine, as
 * CI's are, the corpus is all there is of an earlier find, so it alone must tell a known bug from a
 * new one: the library's event says when the failing input was a corpus entry, and an input the
 * corpus held before the search began is known too, whatever the event says of it.
 */
public final class Before {
  /** proptastic's directory a property saves in, and its corpus's entries, by their names. */
  private record Had(Path files, Set<String> entries) {}

  private final Map<String, Had> properties = new HashMap<>();

  private Before() {}

  /** What {@code chosen}'s properties have now, their corpus where {@code environment} says. */
  static Before of(List<Module.Known> chosen, Map<String, String> environment) {
    var before = new Before();
    for (var each : chosen) {
      var property = each.property();
      var dir = CorpusFiles.dir(Corpus.root(each.module(), environment), property.key());
      var entries =
          CorpusFiles.kept(dir).entries().stream()
              .map(CorpusFiles.Entry::hash)
              .collect(Collectors.toSet());
      before.properties.put(property.id(), new Had(each.module().files(), entries));
    }
    return before;
  }

  /**
   * What {@code id}'s failure said, when the search that says it found {@code counterexample} only
   * met what already failed; none when the find is new, or no event tells.
   */
  Optional<String> met(String id, Optional<String> counterexample) {
    // another counterexample's event is an earlier run's
    return Optional.ofNullable(properties.get(id))
        .flatMap(had -> Event.read(had.files(), id))
        .filter(Event.Failed.class::isInstance)
        .map(Event.Failed.class::cast)
        .filter(failed -> failed.id().equals(counterexample) && had(id, failed))
        .map(failed -> failed.assertion().orElse(""));
  }

  /**
   * Whether {@code failed}, {@code id}'s failure, is one it already had: on a pinned example, its
   * saved counterexample or an entry of its corpus.
   */
  boolean had(String id, Event.Failed failed) {
    return failed.example().isPresent()
        || failed.tries().filter(tries -> tries == 0).isPresent()
        || failed.fromCorpus()
        || kept(id, failed);
  }

  /** Whether the counterexample saved for {@code failed} was in the corpus before the search. */
  private boolean kept(String id, Event.Failed failed) {
    var had = properties.get(id);
    if (had == null) {
      return false;
    }
    try {
      return Counterexamples.read(had.files(), id)
          .filter(saved -> saved.id().equals(failed.id()))
          .filter(saved -> had.entries().contains(CorpusFiles.hash(saved.choices())))
          .isPresent();
    } catch (Failure unreadable) {
      // no telling, so it's said as a find
      return false;
    }
  }
}
