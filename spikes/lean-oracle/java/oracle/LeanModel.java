package oracle;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The compiled Lean model, started once and kept running: each transfer is one JSON line to its
 * stdin, and its answer one JSON line back.
 */
final class LeanModel implements AutoCloseable {
  private static final JsonMapper JSON = new JsonMapper();
  private static final TypeReference<Map<String, Object>> AN_OBJECT = new TypeReference<>() {};

  private final Process process;
  private final BufferedWriter toModel;
  private final BufferedReader fromModel;
  private int answers;
  private long nanosWaiting;

  private LeanModel(Process process) {
    this.process = process;
    this.toModel =
        new BufferedWriter(
            new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    this.fromModel =
        new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
  }

  static LeanModel start(Path executable) {
    try {
      var process =
          new ProcessBuilder(executable.toString())
              .redirectError(ProcessBuilder.Redirect.INHERIT)
              .start();
      return new LeanModel(process);
    } catch (IOException e) {
      throw new UncheckedIOException("couldn't start the Lean model; run `lake build`", e);
    }
  }

  /** The balances after the model makes the transfer, by name. */
  synchronized Map<String, Long> transfer(
      Map<String, Long> balances, String from, String to, long amount) {
    var input = new LinkedHashMap<String, Object>();
    input.put("balances", balances);
    input.put("from", from);
    input.put("to", to);
    input.put("amount", amount);
    long start = System.nanoTime();
    var answer = ask(input);
    nanosWaiting += System.nanoTime() - start;
    answers++;
    if (answer.containsKey("error")) {
      throw new IllegalStateException("the model couldn't read the input: " + answer.get("error"));
    }
    var after = new TreeMap<String, Long>();
    answer.forEach((name, cents) -> after.put(name, ((Number) cents).longValue()));
    return after;
  }

  private Map<String, Object> ask(Map<String, Object> input) {
    try {
      toModel.write(JSON.writeValueAsString(input));
      toModel.newLine();
      toModel.flush();
      String line = fromModel.readLine();
      if (line == null) {
        throw new IllegalStateException("the Lean model stopped");
      }
      return JSON.readValue(line, AN_OBJECT);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** How many answers the model gave, and the mean round trip, for the spike's timings. */
  String timings() {
    double micros = answers == 0 ? 0 : nanosWaiting / 1_000.0 / answers;
    return String.format("the Lean model answered %d transfers, %.0f µs each", answers, micros);
  }

  @Override
  public void close() {
    process.destroy();
  }
}
