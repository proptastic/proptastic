package io.proptastic.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Simple Binary Encoding's layout, with the schema derived as proptastic would derive it: an
 * 8-byte header, then a fixed block of every scalar in order (a record's components inline, as an
 * SBE composite), whole numbers as {@code int64} and booleans as {@code uint8}; then each list as a
 * repeating group of {@code int64}s. Strings would be variable-length data after the groups; the
 * spike's values have none. The reply is template 3 ({@code uint8} outcome, {@code uint8} answer)
 * or 4 ({@code uint8} outcome, {@code int64} answer).
 */
final class SbeCodec implements Codec {
  private final int templateId;

  SbeCodec(int templateId) {
    this.templateId = templateId;
  }

  @Override
  public String name() {
    return "sbe";
  }

  @Override
  public boolean lines() {
    return false;
  }

  @Override
  public byte[] request(List<@Nullable Object> plainValues) {
    var out = new Bytes(64);
    out.putLe(0, 2); // the block's length, set once it's written
    out.putLe(templateId, 2);
    out.putLe(1, 2);
    out.putLe(0, 2);
    var groups = new ArrayList<List<?>>();
    for (var value : plainValues) {
      block(out, value, groups);
    }
    out.setLe(0, out.size - 8, 2);
    for (var group : groups) {
      out.putLe(8, 2);
      out.putLe(group.size(), 2);
      for (var item : group) {
        out.putLe((Long) item, 8);
      }
    }
    return Bytes.framed(out);
  }

  private static void block(Bytes out, @Nullable Object value, List<List<?>> groups) {
    if (value instanceof Long whole) {
      out.putLe(whole, 8);
    } else if (value instanceof Boolean truth) {
      out.put(truth ? 1 : 0);
    } else if (value instanceof Double real) {
      out.putLe(Double.doubleToLongBits(real), 8);
    } else if (value instanceof Map<?, ?> record) {
      for (var component : record.values()) {
        block(out, component, groups);
      }
    } else if (value instanceof List<?> items) {
      groups.add(items);
    } else {
      throw new IllegalArgumentException("not a fixed-width value: " + value);
    }
  }

  @Override
  public Reply reply(byte[] body, List<String> outcomes, boolean answerIsBoolean) {
    int template = (int) Bytes.le(body, 2, 2);
    var outcome = outcomes.get(body[8] & 0xFF);
    return switch (template) {
      case 3 -> new Reply(outcome, body[9] != 0);
      case 4 -> new Reply(outcome, Bytes.le(body, 9, 8));
      default -> throw new IllegalArgumentException("template " + template);
    };
  }
}
