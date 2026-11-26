package com.example;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class ListsProperties {
  /** Round trip: reversing twice gives the list back. */
  @Test
  void reversesTwice() {
    forAll(lists(integers())).check(xs -> assertEquals(xs, Lists.reversed(Lists.reversed(xs))));
  }

  /** Equivalence: sorting matches the JDK's sort. */
  @Test
  void sortsAsTheJdkDoes() {
    forAll(lists(integers()))
        .check(
            xs -> {
              var expected = new ArrayList<>(xs);
              Collections.sort(expected);
              assertEquals(expected, Lists.sorted(xs));
            });
  }
}
