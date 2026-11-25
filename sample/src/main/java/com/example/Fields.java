package com.example;

import java.util.ArrayList;
import java.util.List;

/** Fields on one line, split by {@code |}; a {@code |} or {@code \} inside a field is escaped. */
public final class Fields {
  private Fields() {}

  public static String join(List<String> fields) {
    var out = new StringBuilder();
    for (int i = 0; i < fields.size(); i++) {
      if (i > 0) {
        out.append('|');
      }
      var field = fields.get(i);
      for (int j = 0; j < field.length(); j++) {
        char c = field.charAt(j);
        if (c == '|' || c == '\\') {
          out.append('\\');
        }
        out.append(c);
      }
    }
    return out.toString();
  }

  public static List<String> split(String line) {
    var fields = new ArrayList<String>();
    var field = new StringBuilder();
    boolean escaped = false;
    for (int j = 0; j < line.length(); j++) {
      char c = line.charAt(j);
      if (escaped) {
        field.append(c);
        escaped = false;
      } else if (c == '\\') {
        escaped = true;
      } else if (c == '|') {
        fields.add(field.toString());
        field.setLength(0);
      } else {
        field.append(c);
      }
    }
    fields.add(field.toString());
    return fields;
  }
}
