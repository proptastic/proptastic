package io.proptastic.commands;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * {@code --seed}, which {@code run} and {@code fuzz} take as a failure prints it, {@code 0x} and up
 * to 16 hex digits: checked before the build runs a test, as the CLI checks it reading its line.
 */
final class Seed {
  private static final Pattern FORM = Pattern.compile("0x(?<hex>[0-9a-fA-F]{1,16})");

  private Seed() {}

  /** The seed asked for, if one was; {@code args} is the line as typed, its command first. */
  static Optional<Long> asked(Options asked, List<String> args, Spelling spelling) {
    return asked.value("seed").map(value -> read(value, args, spelling));
  }

  private static long read(String value, List<String> args, Spelling spelling) {
    var matched = FORM.matcher(value);
    if (matched.matches()) {
      return Long.parseUnsignedLong(matched.group("hex"), 16);
    }
    var wrong =
        "--seed takes 0x and up to 16 hex digits, as a failure prints the seed, not " + value;
    if (FORM.matcher("0x" + value).matches()) {
      // a seed copied without its 0x: the line again, with it
      var typed = "--seed=" + value;
      var line = args.stream().skip(1).map(word -> word.equals(typed) ? "--seed=0x" + value : word);
      wrong += ".\n  " + spelling.command(args.get(0), line.toArray(String[]::new));
    }
    throw Failure.Code.OPTION_VALUE.with(wrong);
  }
}
