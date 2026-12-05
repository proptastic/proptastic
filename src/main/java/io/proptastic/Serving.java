package io.proptastic;

import io.proptastic.core.Events;
import io.proptastic.core.Json;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A model's own side of the protocol, for a model written in Java (decision 104): its first line,
 * naming it and its outcomes, then for each line of a try's values, read as JSON, the answer its
 * function gives, or {@code {"error": …}} when the function throws, so the property fails saying
 * what the model said rather than waiting on a model that died.
 */
final class Serving {
  private final String name;
  private final List<Model.Outcome> outcomes;
  private final Function<List<@Nullable Object>, Model.Answer> answer;

  Serving(
      String name,
      List<Model.Outcome> outcomes,
      Function<List<@Nullable Object>, Model.Answer> answer) {
    if (outcomes.isEmpty()) {
      throw new IllegalArgumentException(
          "a model names its outcomes: Model.outcome(\"name\", \"what it means\")");
    }
    this.name = name;
    this.outcomes = List.copyOf(outcomes);
    this.answer = answer;
  }

  /** Answers each line of {@code in} on {@code out}, until {@code in} ends. */
  void serve(BufferedReader in, PrintStream out) {
    out.println(Events.json(hello()));
    out.flush();
    try {
      for (var line = in.readLine(); line != null; line = in.readLine()) {
        out.println(Events.json(answered(line)));
        out.flush();
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Map<String, Object> hello() {
    var named = new ArrayList<Map<String, String>>();
    for (var outcome : outcomes) {
      var each = new LinkedHashMap<String, String>();
      each.put("name", outcome.name());
      each.put("about", outcome.about());
      named.add(each);
    }
    var hello = new LinkedHashMap<String, Object>();
    hello.put("model", name);
    hello.put("outcomes", named);
    return hello;
  }

  private Map<String, @Nullable Object> answered(String line) {
    var said = new LinkedHashMap<String, @Nullable Object>();
    try {
      if (!(Json.read(line) instanceof List<?> values)) {
        throw new IllegalArgumentException("a try's values are a JSON array, not " + line);
      }
      @SuppressWarnings("unchecked") // Json reads an array as a list of plain values
      var given = answer.apply((List<@Nullable Object>) values);
      said.put("outcome", given.outcome());
      said.put("answer", Json.plain(given.value()));
    } catch (RuntimeException failed) {
      said.clear();
      said.put("error", failed.getClass().getSimpleName() + ": " + failed.getMessage());
    }
    return said;
  }
}
