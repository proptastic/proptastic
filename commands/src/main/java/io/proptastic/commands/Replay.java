package io.proptastic.commands;

import io.proptastic.core.Token;
import java.util.Optional;

/**
 * {@code --replay}: alone, no new tries; with a failure's replay token, {@code --replay=pt1_…}, the
 * one input the token holds, of the one property it's from (decision 226).
 */
final class Replay {
  private static final String NAME = "replay";

  private Replay() {}

  /**
   * What {@code --replay} was given, if it's more than a flag, as a build plugin reads one: empty,
   * {@code true} or {@code false}.
   */
  static Optional<String> value(Options asked) {
    return asked
        .value(NAME)
        .filter(value -> !value.isBlank())
        .filter(value -> !value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false"));
  }

  /** {@code =pt1_…}, as {@code --replay} is typed with a value; empty for any other flag. */
  static String said(String name, Options asked) {
    return name.equals(NAME) ? value(asked).map(value -> "=" + value).orElse("") : "";
  }

  /**
   * The token {@code --replay} was given, if one was, checked before the build runs a test: it's a
   * whole one, and the line says which property it's from.
   */
  static Optional<String> token(Options asked) {
    var token = value(asked);
    token.ifPresent(said -> {
      if (Token.parse(said).isEmpty()) {
        throw Failure.Code.OPTION_VALUE.with(
            "--replay takes nothing, or a whole replay token, as a failure prints it, pt1_ and what"
                + " follows, not "
                + said
                + ".");
      }
      if (asked.values("only").isEmpty() && asked.values("at").isEmpty()) {
        throw Failure.Code.OPTION_VALUE.with(
            "--replay with a token runs one property's input: say which property with --only or"
                + " --at, as the failure's replay line does.");
      }
    });
    return token;
  }
}
