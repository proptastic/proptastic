package io.proptastic.protocol;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A model process: the JSON handshake line first, whatever the protocol, then lines or frames.
 * Reads bytes, not characters, so a binary frame after the handshake isn't mangled by a decoder.
 */
final class Pipe implements AutoCloseable {
  private final Process process;
  private final OutputStream toModel;
  private final InputStream fromModel;
  final Map<?, ?> hello;
  final List<String> outcomes = new ArrayList<>();
  final long startNanos;

  Pipe(List<String> command) throws IOException {
    long started = System.nanoTime();
    process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    toModel = new BufferedOutputStream(process.getOutputStream(), 1 << 16);
    fromModel = new BufferedInputStream(process.getInputStream(), 1 << 16);
    hello = (Map<?, ?>) io.proptastic.core.Json.read(new String(line(), StandardCharsets.UTF_8));
    startNanos = System.nanoTime() - started;
    for (var outcome : (List<?>) hello.get("outcomes")) {
      outcomes.add(String.valueOf(((Map<?, ?>) outcome).get("name")));
    }
  }

  /** Sends a request and returns the reply's body: the line without its newline, or the frame. */
  byte[] ask(byte[] request, boolean lines) throws IOException {
    toModel.write(request);
    toModel.flush();
    return lines ? line() : frame();
  }

  private byte[] line() throws IOException {
    var out = new ByteArrayOutputStream(64);
    for (int b = fromModel.read(); b != '\n'; b = fromModel.read()) {
      if (b < 0) {
        throw new IOException("the model stopped");
      }
      out.write(b);
    }
    return out.toByteArray();
  }

  private byte[] frame() throws IOException {
    var length = fromModel.readNBytes(4);
    if (length.length < 4) {
      throw new IOException("the model stopped");
    }
    return fromModel.readNBytes((int) Bytes.le(length, 0, 4));
  }

  @Override
  public void close() {
    process.destroy();
  }
}
