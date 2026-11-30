package io.proptastic.core;

import java.util.List;

/** Two properties in one plain {@code main}, with no test framework. */
final class PlainMain {
  private PlainMain() {}

  static List<Caller> main() {
    var first = Caller.find();
    var second = Caller.find();
    return List.of(first, second);
  }
}
