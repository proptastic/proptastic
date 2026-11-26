package showcase;

import java.util.ArrayList;

/** Trades to and from one line, {@code AAPL|100|BUY}, with {@code \} escaping. */
final class Codec {
  private Codec() {}

  static String encode(Trade trade) {
    return escape(trade.symbol()) + "|" + trade.quantity() + "|" + trade.side();
  }

  static Trade decode(String line) {
    var fields = new ArrayList<String>();
    var field = new StringBuilder();
    for (int at = 0; at < line.length(); at++) {
      char next = line.charAt(at);
      if (next == '\\') {
        field.append(line.charAt(++at));
      } else if (next == '|') {
        fields.add(field.toString());
        field.setLength(0);
      } else {
        field.append(next);
      }
    }
    fields.add(field.toString());
    return new Trade(
        fields.get(0), Long.parseLong(fields.get(1)), Trade.Side.valueOf(fields.get(2)));
  }

  /** The same, forgetting to escape: a symbol holding {@code |} doesn't come back. */
  static String encodeNaively(Trade trade) {
    return trade.symbol() + "|" + trade.quantity() + "|" + trade.side();
  }

  static String escape(String text) {
    return text.replace("\\", "\\\\").replace("|", "\\|");
  }

  static String unescape(String text) {
    var out = new StringBuilder();
    for (int at = 0; at < text.length(); at++) {
      char next = text.charAt(at);
      out.append(next == '\\' ? text.charAt(++at) : next);
    }
    return out.toString();
  }
}
