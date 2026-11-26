package com.example;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class FieldsProperties {
  /**
   * Round trip: two fields joined then split come back. Only a field holding {@code |} or {@code \}
   * reaches the escaping, and random strings rarely hold one.
   */
  @Test
  void twoFieldsRoundTrip() {
    forAll(strings(), strings())
        .check(
            (first, second) ->
                assertEquals(
                    List.of(first, second), Fields.split(Fields.join(List.of(first, second)))));
  }
}
