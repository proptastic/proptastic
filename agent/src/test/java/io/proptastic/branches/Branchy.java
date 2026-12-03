package io.proptastic.branches;

/** Code with branches whose edges are known: a sign, a switch and a handler. */
public final class Branchy {
  private Branchy() {}

  public static int sign(int number) {
    if (number < 0) {
      return -1;
    }
    return number == 0 ? 0 : 1;
  }

  public static String day(int day) {
    return switch (day) {
      case 0 -> "sunday";
      case 6 -> "saturday";
      default -> "weekday";
    };
  }

  public static int parsed(String text) {
    try {
      return Integer.parseInt(text);
    } catch (NumberFormatException notANumber) {
      return -1;
    }
  }
}
