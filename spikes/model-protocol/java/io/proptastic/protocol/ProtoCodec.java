package io.proptastic.protocol;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Protocol Buffers' wire format, with the schema derived as proptastic would derive it: a try's
 * values are an {@code Ask} message, field {@code n} the n-th value; a record is a nested message,
 * field {@code n} its n-th component; whole numbers are {@code sint64}; a list of numbers is a
 * packed repeated field. The reply is {@code Answer { uint32 outcome = 1; answer = 2 }}, the
 * outcome by its place in the handshake's list. By hand, with no dependency: protobuf-java's
 * generated classes need a {@code .proto} per model, which proptastic doesn't have.
 */
final class ProtoCodec implements Codec {
  @Override
  public String name() {
    return "proto";
  }

  @Override
  public boolean lines() {
    return false;
  }

  @Override
  public byte[] request(List<@Nullable Object> plainValues) {
    var out = new Bytes(64);
    int number = 1;
    for (var value : plainValues) {
      field(out, number++, value);
    }
    return Bytes.framed(out);
  }

  private static void tag(Bytes out, int number, int wire) {
    out.putVarint(((long) number << 3) | wire);
  }

  private static void field(Bytes out, int number, @Nullable Object value) {
    if (value == null) {
      return;
    }
    if (value instanceof Long whole) {
      if (whole != 0) {
        tag(out, number, 0);
        out.putVarint((whole << 1) ^ (whole >> 63));
      }
    } else if (value instanceof Boolean truth) {
      if (truth) {
        tag(out, number, 0);
        out.put(1);
      }
    } else if (value instanceof Double real) {
      tag(out, number, 1);
      out.putLe(Double.doubleToLongBits(real), 8);
    } else if (value instanceof String text) {
      var utf8 = text.getBytes(StandardCharsets.UTF_8);
      tag(out, number, 2);
      out.putVarint(utf8.length);
      out.put(utf8, 0, utf8.length);
    } else if (value instanceof Map<?, ?> record) {
      var nested = new Bytes(64);
      int component = 1;
      for (var entry : record.values()) {
        field(nested, component++, entry);
      }
      delimited(out, number, nested);
    } else if (value instanceof List<?> items) {
      if (!items.isEmpty() && items.get(0) instanceof Long) {
        var packed = new Bytes(items.size() * 2);
        for (var item : items) {
          long whole = (Long) item;
          packed.putVarint((whole << 1) ^ (whole >> 63));
        }
        delimited(out, number, packed);
      } else {
        for (var item : items) {
          field(out, number, item);
        }
      }
    } else {
      throw new IllegalArgumentException("not a plain value: " + value);
    }
  }

  private static void delimited(Bytes out, int number, Bytes nested) {
    tag(out, number, 2);
    out.putVarint(nested.size);
    out.put(nested.data, 0, nested.size);
  }

  @Override
  public Reply reply(byte[] body, List<String> outcomes, boolean answerIsBoolean) {
    long outcome = 0;
    long answer = 0;
    int at = 0;
    while (at < body.length) {
      long[] tag = varint(body, at);
      at = (int) tag[1];
      long[] value = varint(body, at);
      at = (int) value[1];
      switch ((int) (tag[0] >>> 3)) {
        case 1 -> outcome = value[0];
        case 2 -> answer = value[0];
        default -> {
          // A field this side doesn't know: a newer model's, skipped as proto3 says.
        }
      }
    }
    Object said = answerIsBoolean ? answer != 0 : (answer >>> 1) ^ -(answer & 1);
    return new Reply(outcomes.get((int) outcome), said);
  }

  /** The varint at {@code at}, and where the next starts. */
  private static long[] varint(byte[] bytes, int at) {
    long n = 0;
    int shift = 0;
    while (true) {
      int b = bytes[at++] & 0xFF;
      n |= (long) (b & 0x7F) << shift;
      if (b < 0x80) {
        return new long[] {n, at};
      }
      shift += 7;
    }
  }
}
