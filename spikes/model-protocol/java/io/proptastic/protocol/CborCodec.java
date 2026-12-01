package io.proptastic.protocol;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * CBOR (RFC 8949): JSON's values in binary, self-describing, so no schema. The subset a model's
 * values need, by hand: no dependency, as proptastic has none.
 */
final class CborCodec implements Codec {
  @Override
  public String name() {
    return "cbor";
  }

  @Override
  public boolean lines() {
    return false;
  }

  @Override
  public byte[] request(List<@Nullable Object> plainValues) {
    var out = new Bytes(64);
    write(out, plainValues);
    return Bytes.framed(out);
  }

  @Override
  public Reply reply(byte[] body, List<String> outcomes, boolean answerIsBoolean) {
    var said = (Map<?, ?>) new Reader(body).value();
    return new Reply(String.valueOf(said.get("outcome")), said.get("answer"));
  }

  private static void head(Bytes out, int major, long n) {
    int type = major << 5;
    if (n < 24) {
      out.put(type + (int) n);
    } else if (n < 0x100) {
      out.put(type + 24);
      out.putBe(n, 1);
    } else if (n < 0x10000) {
      out.put(type + 25);
      out.putBe(n, 2);
    } else if (n < 0x100000000L) {
      out.put(type + 26);
      out.putBe(n, 4);
    } else {
      out.put(type + 27);
      out.putBe(n, 8);
    }
  }

  static void write(Bytes out, @Nullable Object value) {
    if (value == null) {
      out.put(0xf6);
    } else if (value instanceof Boolean truth) {
      out.put(truth ? 0xf5 : 0xf4);
    } else if (value instanceof Long number) {
      if (number >= 0) {
        head(out, 0, number);
      } else {
        head(out, 1, -1 - number);
      }
    } else if (value instanceof Double number) {
      out.put(0xfb);
      out.putBe(Double.doubleToLongBits(number), 8);
    } else if (value instanceof String text) {
      var utf8 = text.getBytes(StandardCharsets.UTF_8);
      head(out, 3, utf8.length);
      out.put(utf8, 0, utf8.length);
    } else if (value instanceof List<?> items) {
      head(out, 4, items.size());
      for (var item : items) {
        write(out, item);
      }
    } else if (value instanceof Map<?, ?> map) {
      head(out, 5, map.size());
      for (var entry : map.entrySet()) {
        write(out, String.valueOf(entry.getKey()));
        write(out, entry.getValue());
      }
    } else {
      throw new IllegalArgumentException("not a plain value: " + value);
    }
  }

  /** Reads one value at a time from a body. */
  static final class Reader {
    private final byte[] bytes;
    private int at;

    Reader(byte[] bytes) {
      this.bytes = bytes;
    }

    @Nullable Object value() {
      int first = bytes[at++] & 0xFF;
      int major = first >>> 5;
      int info = first & 31;
      if (major == 7) {
        return switch (info) {
          case 20 -> false;
          case 21 -> true;
          case 22 -> null;
          case 27 -> {
            long bits = Bytes.be(bytes, at, 8);
            at += 8;
            yield Double.longBitsToDouble(bits);
          }
          default -> throw new IllegalArgumentException("simple value " + info);
        };
      }
      long arg = argument(info);
      return switch (major) {
        case 0 -> arg;
        case 1 -> -1 - arg;
        case 3 -> {
          var text = new String(bytes, at, (int) arg, StandardCharsets.UTF_8);
          at += (int) arg;
          yield text;
        }
        case 4 -> {
          var items = new ArrayList<@Nullable Object>((int) arg);
          for (long k = 0; k < arg; k++) {
            items.add(value());
          }
          yield items;
        }
        case 5 -> {
          var map = new LinkedHashMap<String, @Nullable Object>();
          for (long k = 0; k < arg; k++) {
            map.put(String.valueOf(value()), value());
          }
          yield map;
        }
        default -> throw new IllegalArgumentException("major type " + major);
      };
    }

    private long argument(int info) {
      if (info < 24) {
        return info;
      }
      int width = 1 << (info - 24);
      long n = Bytes.be(bytes, at, width);
      at += width;
      return n;
    }
  }
}
