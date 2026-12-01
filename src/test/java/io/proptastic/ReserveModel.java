package io.proptastic;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * A model speaking the protocol, for the tests: a desk's decision, whether an order of {@code
 * quantity} fits beside {@code held} within {@code limit}. One JSON array of those three in, the
 * outcome and the answer out.
 */
final class ReserveModel {
  private ReserveModel() {}

  public static void main(String[] arguments) throws Exception {
    System.out.println(
        "{\"model\":\"Desk.reserve\",\"outcomes\":[{\"name\":\"approved\",\"about\":\"it fits\"},"
            + "{\"name\":\"rejected\",\"about\":\"it would breach the limit\"}],"
            + "\"proved\":[\"reserve_keeps_within\"]}");
    var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    for (var line = in.readLine(); line != null; line = in.readLine()) {
      var numbers = (java.util.List<?>) io.proptastic.core.Json.read(line);
      long held = (Long) numbers.get(0);
      long quantity = (Long) numbers.get(1);
      long limit = (Long) numbers.get(2);
      boolean fits = held + quantity <= limit;
      System.out.println(
          "{\"outcome\":\"%s\",\"answer\":%s}".formatted(fits ? "approved" : "rejected", fits));
    }
  }

  /** The command that starts this model with the tests' own Java and classpath. */
  static Model started() {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    return Proptastic.command(
        java, "-cp", System.getProperty("java.class.path"), ReserveModel.class.getName());
  }
}
