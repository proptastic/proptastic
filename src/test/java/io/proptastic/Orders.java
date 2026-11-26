package io.proptastic;

import java.util.List;
import java.util.Optional;

/** Records nested in a class of their own, as a project keeps its domain types. */
final class Orders {
  private Orders() {}

  enum Status {
    OPEN,
    SHIPPED
  }

  record Line(String sku, int quantity, Status status) {}

  record Order(String customer, List<Line> lines, Optional<Line> gift) {}
}
