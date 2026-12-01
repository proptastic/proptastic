package io.proptastic.protocol;

import io.proptastic.core.Events;
import io.proptastic.core.Json;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** JSON lines with proptastic's own writer and reader, as {@code Model.Running} uses them. */
final class JsonCodec implements Codec {
  @Override
  public String name() {
    return "json";
  }

  @Override
  public boolean lines() {
    return true;
  }

  @Override
  public byte[] request(List<@Nullable Object> plainValues) {
    return (Events.json(plainValues) + "\n").getBytes(StandardCharsets.UTF_8);
  }

  @Override
  public Reply reply(byte[] body, List<String> outcomes, boolean answerIsBoolean) {
    var said = (Map<?, ?>) Json.read(new String(body, StandardCharsets.UTF_8));
    return new Reply(String.valueOf(said.get("outcome")), said.get("answer"));
  }
}
