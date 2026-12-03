package io.proptastic.targets;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;

import io.proptastic.Domain;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The properties the worker's kit sends FUZZ for: never run by this module's own tests. */
@Tag("target")
class CodesProperties {
  static Domain<List<Integer>> headers() {
    return lists(integers().atLeast(0).atMost(31)).ofSize(atLeast(6), atMost(8));
  }

  @Test
  void aHeaderReads() {
    forAll(headers()).check(Codes::read);
  }

  @Test
  void aHeaderHasCodes() {
    forAll(headers()).check(codes -> org.junit.jupiter.api.Assertions.assertFalse(codes.isEmpty()));
  }

  @Test
  void aHeaderNeverHangs() {
    forAll(headers()).check(Codes::hangs);
  }

  @Test
  void notAProperty() {
    Codes.read(List.of(1, 2, 3));
  }
}
