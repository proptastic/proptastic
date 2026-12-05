package io.proptastic;

import static io.proptastic.Model.answer;
import static io.proptastic.Model.outcome;

import java.util.List;

/** A leap-year model served with {@link Model#serve}, as a reader writes one, for the tests. */
final class LeapModel {
  private LeapModel() {}

  public static void main(String[] arguments) {
    Model.serve(
        "LeapYear",
        List.of(outcome("leap", "a leap year"), outcome("common", "a common year")),
        values -> {
          long year = (Long) values.get(0);
          if (year < 0) {
            throw new IllegalArgumentException("no year before 0");
          }
          boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
          return answer(leap ? "leap" : "common", leap);
        });
  }
}
