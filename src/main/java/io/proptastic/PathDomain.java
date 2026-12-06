package io.proptastic;

import io.proptastic.core.Spans;
import io.proptastic.paths.PathProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Path text under a profile's rules (decision 120): one to five names joined by its separator, each
 * an ordinary name or, one in four, one of its hostile names, which {@link PathHazard} draws; one
 * try in 8, one of its edges. A counterexample shrinks toward {@code a}: one ordinary name, its
 * first character.
 */
final class PathDomain extends Domain<String> {
  /** How often a path is one of its profile's edges. */
  private static final double EDGE = 1.0 / Domain.EDGES_ONE_IN;

  /** How often a name is a hostile one. */
  private static final double HOSTILE = 0.25;

  /** How often a path goes on to another name. */
  private static final double MORE = 0.4;

  static final int MOST_NAMES = 5;

  private final PathProfile profile;
  private final PathRules rules;
  private final Domain<String> names;

  PathDomain(PathProfile profile) {
    this.profile = profile;
    this.rules = PathRules.of(profile);
    this.names = Domain.of("name", this::name);
  }

  @Override
  String shape() {
    return "paths(" + profile.name().toLowerCase(Locale.ROOT) + ")";
  }

  @Override
  String drawFrom(Source source) {
    int mark = source.mark();
    if (source.edge(EDGE)) {
      var edges = rules.edges();
      return edge(source, mark, edges.get((int) source.even(edges.size() - 1L)));
    }
    int span = source.open(Spans.Label.LIST);
    var path = new StringBuilder(source.draw(Spans.Label.ELEMENT, names));
    for (int count = 1; count < MOST_NAMES; count++) {
      int flag = source.mark();
      if (!source.flag(MORE)) {
        break;
      }
      path.append(rules.separator()).append(source.draw(Spans.Label.ELEMENT, flag, names));
    }
    source.close(span);
    return path.toString();
  }

  /** One name of a path: an ordinary one, or one of the profile's hostile ones. */
  private String name(Source source) {
    var name = PathNames.name(source);
    if (!source.flag(HOSTILE)) {
      return source.flag(PathNames.EXTENSION) ? name + "." + PathNames.extension(source) : name;
    }
    var hazards = rules.hazards();
    var hazard = hazards.get((int) source.even(hazards.size() - 1L));
    return hazard.draw(source, name, rules.other());
  }

  /** No edge, then each name's choices, each past the first after a flag, then the end's flag. */
  @Override
  long @Nullable [] plainChoices(String path) {
    var parts = path.split(Pattern.quote(rules.separator()), -1);
    if (parts.length > MOST_NAMES) {
      return null;
    }
    var choices = new ArrayList<Long>(List.of(0L));
    for (int at = 0; at < parts.length; at++) {
      var name = nameChoices(parts[at]);
      if (name == null) {
        return null;
      }
      if (at > 0) {
        choices.add(1L);
      }
      choices.addAll(name);
    }
    if (parts.length < MOST_NAMES) {
      choices.add(0L);
    }
    return choices.stream().mapToLong(Long::longValue).toArray();
  }

  /**
   * The choices {@link #name} draws {@code name} from, or null if it can't: as a hostile name if
   * it's one, so an edge such as {@code aux.txt}, which an ordinary name can spell too, shrinks
   * among the devices.
   */
  private @Nullable List<Long> nameChoices(String name) {
    var hazards = rules.hazards();
    for (int index = 0; index < hazards.size(); index++) {
      var hostile = hazards.get(index).choices(name, rules.other());
      if (hostile != null) {
        var out = new ArrayList<>(hostile.name());
        out.addAll(List.of(1L, (long) index));
        out.addAll(hostile.rest());
        return out;
      }
    }
    return ordinaryChoices(name);
  }

  /** The choices an ordinary name, {@code a.txt}, is drawn from, or null if it isn't one. */
  private static @Nullable List<Long> ordinaryChoices(String text) {
    int dot = text.indexOf('.');
    var out = PathNames.nameChoices(dot < 0 ? text : text.substring(0, dot));
    var extension = dot < 0 ? null : PathNames.extensionChoices(text.substring(dot + 1));
    if (out == null || (dot >= 0 && extension == null)) {
      return null;
    }
    out.add(0L);
    out.add(extension == null ? 0L : 1L);
    if (extension != null) {
      out.addAll(extension);
    }
    return out;
  }
}
