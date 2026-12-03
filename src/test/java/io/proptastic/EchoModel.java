package io.proptastic;

import io.proptastic.core.Events;
import io.proptastic.core.Json;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A model speaking the protocol, for the tests: it answers each try's one value as it read it, an
 * array backwards, so a set the code answers in its own order is compared as a set, and a number
 * past 64 bits comes back with every digit.
 */
final class EchoModel {
  private EchoModel() {}

  public static void main(String[] arguments) throws Exception {
    System.out.println(
        "{\"model\":\"Echo\",\"outcomes\":[{\"name\":\"echoed\",\"about\":\"what it read\"}]}");
    var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    for (var line = in.readLine(); line != null; line = in.readLine()) {
      var value = ((List<?>) Json.read(line)).get(0);
      if (value instanceof List<?> items) {
        var backwards = new ArrayList<Object>(items);
        Collections.reverse(backwards);
        value = backwards;
      }
      System.out.println("{\"outcome\":\"echoed\",\"answer\":" + Events.json(value) + "}");
    }
  }

  /** The command that starts this model with the tests' own Java and classpath. */
  static Model started() {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    return Proptastic.command(
        java, "-cp", System.getProperty("java.class.path"), EchoModel.class.getName());
  }
}
