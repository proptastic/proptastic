package io.proptastic.protocol;


import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.longs;

import io.proptastic.ShippedModel;
import io.proptastic.core.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import org.jspecify.annotations.Nullable;

/**
 * The spike's measurements. {@code run} times calls to a model over each protocol, interleaved so
 * drift hits each alike; {@code codec} times proptastic's side of each codec with no process;
 * {@code requests} writes requests for a model's own in-process bench; {@code property} times a
 * whole {@code .follows} run against a plain {@code check}.
 */
public final class Bench {
  /** An order of {@code quantity} at a desk holding {@code position} and {@code reserved}. */
  record Order(long position, long reserved, long quantity, long limit) {}

  /** A start and a run of trades. */
  record Trades(long start, List<Long> trades) {}

  static final int POOL = 1024;
  static final int TRADES = Integer.getInteger("trades", 1000);

  public static void main(String[] arguments) throws Exception {
    switch (arguments[0]) {
      case "run" -> run(arguments);
      case "codec" -> codec(arguments[1], Integer.parseInt(arguments[2]));
      case "requests" -> requests(arguments[1], Path.of(arguments[2]));
      case "property" -> property(arguments);
      default -> throw new IllegalArgumentException(arguments[0]);
    }
  }

  static Object[][] pool(String payload) {
    var random = new Random(0x5eed);
    var pool = new Object[POOL][];
    for (int i = 0; i < POOL; i++) {
      if (payload.equals("order")) {
        long position = random.nextInt(101);
        long reserved = random.nextInt(51);
        long quantity = 1 + random.nextInt(30);
        long limit = Math.max(0, position + reserved + quantity + random.nextInt(5) - 2);
        pool[i] = new Object[] {new Order(position, reserved, quantity, limit)};
      } else {
        var trades = new ArrayList<Long>(TRADES);
        for (int k = 0; k < TRADES; k++) {
          trades.add((long) random.nextInt(1001));
        }
        pool[i] = new Object[] {new Trades(random.nextInt(1001), trades)};
      }
    }
    return pool;
  }

  /** What the model should say: the outcome, and the answer. */
  static Object[] expected(Object[] values) {
    if (values[0] instanceof Order order) {
      long held = order.position() + order.reserved() + order.quantity();
      var outcome = held < order.limit() ? "fits" : held == order.limit() ? "fills" : "breach";
      return new Object[] {outcome, held <= order.limit()};
    }
    var trades = (Trades) values[0];
    long position = trades.start();
    for (long trade : trades.trades()) {
      position += trade;
    }
    return new Object[] {trades.trades().isEmpty() ? "flat" : "moved", position};
  }

  static List<@Nullable Object> plain(Object[] values) {
    var plain = new ArrayList<@Nullable Object>(values.length);
    for (var value : values) {
      plain.add(Json.plain(value));
    }
    return plain;
  }

  static List<Codec> codecs(String payload) {
    return List.of(
        new JsonCodec(), new CborCodec(), new ProtoCodec(), new SbeCodec(payload.equals("order") ? 1 : 2));
  }

  /** {@code run <payload> <runs> <calls> <floor?> <model command…>}. */
  static void run(String[] arguments) throws Exception {
    var payload = arguments[1];
    int runs = Integer.parseInt(arguments[2]);
    int calls = Integer.parseInt(arguments[3]);
    boolean floor = arguments[4].equals("floor");
    var model = List.of(Arrays.copyOfRange(arguments, 5, arguments.length));
    var pool = pool(payload);
    var lanes = new ArrayList<Lane>();
    lanes.add(new Lane("shipped json", null, command(model, payload, "json"), pool));
    for (var codec : codecs(payload)) {
      lanes.add(new Lane(codec.name(), codec, command(model, payload, codec.name()), pool));
    }
    if (floor) {
      lanes.add(new Lane("floor", null, command(model, payload, "floor"), pool));
    }
    for (var lane : lanes) {
      lane.open(runs * calls);
    }
    for (var lane : lanes) {
      lane.cold(100);
    }
    for (var lane : lanes) {
      lane.calls(calls * 2, false);
    }
    for (int run = 0; run < runs; run++) {
      for (var lane : lanes) {
        lane.calls(calls, true);
      }
    }
    System.out.printf(
        "%-13s %7s %8s %7s %7s %9s %9s %9s %7s %7s %7s %7s %7s%n",
        "protocol", "startMs", "first100", "reqB", "replyB", "usPerCall", "min", "max", "p50",
        "p99", "encNs", "pipeNs", "decNs");
    for (var lane : lanes) {
      System.out.println(lane.summary());
      lane.close();
    }
  }

  static List<String> command(List<String> model, String payload, String format) {
    var command = new ArrayList<>(model);
    command.add(payload);
    command.add(format);
    return command;
  }

  /** One protocol against its own model process. */
  static final class Lane {
    final String name;
    final @Nullable Codec codec;
    final List<String> command;
    final Object[][] pool;
    @Nullable Pipe pipe;
    @Nullable ShippedModel shipped;
    long startNanos;
    long first100Nanos;
    long[] latencies = new long[0];
    int measured;
    final List<Double> runMeans = new ArrayList<>();
    long encodeNanos;
    long pipeNanos;
    long decodeNanos;
    long requestBytes;
    long replyBytes;
    int next;
    static final byte[] FLOOR = {2, 0, 0, 0, 0, 1};

    Lane(String name, @Nullable Codec codec, List<String> command, Object[][] pool) {
      this.name = name;
      this.codec = codec;
      this.command = command;
      this.pool = pool;
    }

    void open(int capacity) throws IOException {
      latencies = new long[capacity];
      long started = System.nanoTime();
      if (name.equals("shipped json")) {
        shipped = ShippedModel.start(command.toArray(String[]::new));
        startNanos = System.nanoTime() - started;
      } else {
        pipe = new Pipe(command);
        startNanos = pipe.startNanos;
      }
    }

    void cold(int calls) throws IOException {
      long started = System.nanoTime();
      for (int i = 0; i < calls; i++) {
        call(false);
      }
      first100Nanos = System.nanoTime() - started;
    }

    void calls(int calls, boolean measure) throws IOException {
      long started = System.nanoTime();
      for (int i = 0; i < calls; i++) {
        long took = call(measure);
        if (measure) {
          latencies[measured++] = took;
        }
      }
      if (measure) {
        runMeans.add((System.nanoTime() - started) / 1000.0 / calls);
      }
    }

    /** One call, checked against the expected answer; returns its nanoseconds. */
    long call(boolean measure) throws IOException {
      var values = pool[next++ % pool.length];
      var expected = expected(values);
      if (shipped != null) {
        long t0 = System.nanoTime();
        var said = shipped.ask(values);
        long took = System.nanoTime() - t0;
        check(expected, said[0], said[1]);
        return took;
      }
      var pipe = Objects.requireNonNull(this.pipe);
      if (codec == null) {
        long t0 = System.nanoTime();
        pipe.ask(FLOOR, false);
        return System.nanoTime() - t0;
      }
      long t0 = System.nanoTime();
      var request = codec.request(plain(values));
      long t1 = System.nanoTime();
      var body = pipe.ask(request, codec.lines());
      long t2 = System.nanoTime();
      var reply = codec.reply(body, pipe.outcomes, values[0] instanceof Order);
      long t3 = System.nanoTime();
      check(expected, reply.outcome(), reply.answer());
      if (measure) {
        encodeNanos += t1 - t0;
        pipeNanos += t2 - t1;
        decodeNanos += t3 - t2;
        requestBytes += request.length;
        replyBytes += body.length + (codec.lines() ? 1 : 4);
      }
      return t3 - t0;
    }

    void check(Object[] expected, Object outcome, @Nullable Object answer) {
      if (!expected[0].equals(outcome) || !expected[1].equals(answer)) {
        throw new AssertionError(
            name + ": expected " + Arrays.toString(expected) + ", said " + outcome + " " + answer);
      }
    }

    String summary() {
      var sorted = Arrays.copyOf(latencies, measured);
      Arrays.sort(sorted);
      var means = runMeans.stream().sorted().toList();
      double median = means.get(means.size() / 2);
      int n = Math.max(1, measured);
      return String.format(
          Locale.ROOT,
          "%-13s %7.1f %8.2f %7d %7d %9.2f %9.2f %9.2f %7.2f %7.2f %7d %7d %7d",
          name,
          startNanos / 1e6,
          first100Nanos / 1e6,
          requestBytes / n,
          replyBytes / n,
          median,
          means.get(0),
          means.get(means.size() - 1),
          sorted[sorted.length / 2] / 1000.0,
          sorted[(int) (sorted.length * 0.99)] / 1000.0,
          encodeNanos / n,
          pipeNanos / n,
          decodeNanos / n);
    }

    void close() {
      if (shipped != null) {
        shipped.close();
      }
      if (pipe != null) {
        pipe.close();
      }
    }
  }

  /** {@code codec <payload> <iterations>}: proptastic's side of each codec, in process. */
  static void codec(String payload, int iterations) {
    var pool = pool(payload);
    var plains = new ArrayList<List<@Nullable Object>>();
    for (var values : pool) {
      plains.add(plain(values));
    }
    boolean order = payload.equals("order");
    var outcomes = order ? List.of("fits", "fills", "breach") : List.of("flat", "moved");
    System.out.printf("%-6s %9s %9s %9s %9s%n", "codec", "plainNs", "encodeNs", "decodeNs", "runs");
    for (int round = 0; round < 3; round++) {
      long sink = 0;
      long started = System.nanoTime();
      for (int i = 0; i < iterations; i++) {
        sink += plain(pool[i % POOL]).size();
      }
      long plainNs = (System.nanoTime() - started) / iterations;
      for (var codec : codecs(payload)) {
        var reply = sampleReply(codec, order);
        started = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
          sink += codec.request(plains.get(i % POOL)).length;
        }
        long encodeNs = (System.nanoTime() - started) / iterations;
        started = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
          sink += codec.reply(reply, outcomes, order).outcome().length();
        }
        long decodeNs = (System.nanoTime() - started) / iterations;
        System.out.printf(
            "%-6s %9d %9d %9d %9s%n", codec.name(), plainNs, encodeNs, decodeNs, "round " + round);
      }
      if (sink == 42) {
        System.out.println();
      }
    }
  }

  /** A reply as the model writes it, without its frame or newline. */
  static byte[] sampleReply(Codec codec, boolean order) {
    return switch (codec.name()) {
      case "json" ->
          (order ? "{\"answer\":true,\"outcome\":\"fits\"}" : "{\"answer\":502123,\"outcome\":\"moved\"}")
              .getBytes(StandardCharsets.UTF_8);
      case "cbor" -> {
        var out = new Bytes(32);
        var said = new java.util.LinkedHashMap<String, Object>();
        said.put("outcome", order ? "fits" : "moved");
        said.put("answer", order ? (Object) true : (Object) 502123L);
        CborCodec.write(out, said);
        yield out.toArray();
      }
      case "proto" -> {
        var out = new Bytes(16);
        out.put(0x08);
        out.put(order ? 0 : 1);
        out.put(0x10);
        out.putVarint(order ? 1 : 502123L * 2);
        yield out.toArray();
      }
      default -> {
        var out = new Bytes(24);
        out.putLe(order ? 2 : 9, 2);
        out.putLe(order ? 3 : 4, 2);
        out.putLe(1, 2);
        out.putLe(0, 2);
        out.put(order ? 0 : 1);
        out.putLe(order ? 1 : 502123L, order ? 1 : 8);
        yield out.toArray();
      }
    };
  }

  /** {@code requests <payload> <dir>}: the pool's requests in each protocol, for a model's bench. */
  static void requests(String payload, Path dir) throws IOException {
    Files.createDirectories(dir);
    var pool = pool(payload);
    for (var codec : codecs(payload)) {
      try (var out = Files.newOutputStream(dir.resolve(payload + "." + codec.name()))) {
        for (var values : pool) {
          out.write(codec.request(plain(values)));
        }
      }
    }
  }

  /** {@code property <runs> <tries> <model command…>}: a whole .follows run, and a plain check. */
  static void property(String[] arguments) {
    int runs = Integer.parseInt(arguments[1]);
    int tries = Integer.parseInt(arguments[2]);
    var model = new ArrayList<>(List.of(Arrays.copyOfRange(arguments, 3, arguments.length)));
    model.add("order");
    model.add("json");
    var orders =
        domain(
            longs().atLeast(0).atMost(100),
            longs().atLeast(0).atMost(50),
            longs().atLeast(1).atMost(30),
            longs().atLeast(-2).atMost(2),
            (position, reserved, quantity, slack) ->
                new Order(
                    position, reserved, quantity, Math.max(0, position + reserved + quantity + slack)));
    for (int run = 0; run < runs; run++) {
      long started = System.nanoTime();
      forAll(orders)
          .tries(tries)
          .follows(
              io.proptastic.Proptastic.command(model.toArray(String[]::new)),
              order -> order.position() + order.reserved() + order.quantity() <= order.limit());
      long follows = System.nanoTime() - started;
      started = System.nanoTime();
      forAll(orders)
          .tries(tries)
          .check(
              order -> {
                if (order.position() + order.reserved() + order.quantity() < -1) {
                  throw new AssertionError();
                }
              });
      long check = System.nanoTime() - started;
      System.out.printf(
          Locale.ROOT,
          "run %d: follows %.1f ms (%.2f us/try), check %.1f ms (%.2f us/try)%n",
          run,
          follows / 1e6,
          follows / 1e3 / tries,
          check / 1e6,
          check / 1e3 / tries);
    }
  }
}
