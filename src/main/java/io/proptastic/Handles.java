package io.proptastic;

import io.proptastic.core.Handle;
import io.proptastic.core.Plain;
import java.util.regex.Pattern;

/**
 * Values a step makes that later steps use, such as an account it opens: {@code var accounts =
 * handles("account")}. A step keeps one with {@link #keep}, {@code .step("open", bank ->
 * accounts.keep(bank.open()))}; as another step's argument, {@code .step("deposit", accounts,
 * amounts(), Bank::deposit)}, the handles draw one the run kept and hasn't dropped. A step with
 * none to draw is skipped, as one whose precondition doesn't hold.
 *
 * <p>A failure names each by its order, {@code var account1 = open()} then {@code deposit(account1,
 * 1)}, and pins it {@code step("deposit", handle("account", 1), 1L)}. The pick is a choice among
 * the live ones, the first kept the simplest, so when shrinking deletes the step that made one, the
 * steps that used it use another, or are skipped when none is left.
 *
 * @param <T> the values kept
 */
public final class Handles<T> implements Argument<Object, T> {
  /** A name a handle's number can follow and still read as one word: {@code account1}. */
  private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(?<![0-9])");

  private final String name;

  Handles(String name) {
    if (!NAME.matcher(name).matches()) {
      throw new IllegalArgumentException(
          Plain.format(
              "handles are named as a word a number can follow, such as \"account\": \"%s\"",
              name));
    }
    this.name = name;
  }

  /** The name each handle is printed with, before its number: {@code account}. */
  String name() {
    return name;
  }

  /**
   * Keeps {@code value}, which the step running made, for later steps to draw: {@code
   * accounts.keep(bank.open())}. Returns it. Outside a step it does nothing.
   */
  public T keep(T value) {
    Pool.current().ifPresent(pool -> pool.keep(name, value));
    return value;
  }

  /**
   * The step running is done with {@code value}, such as an account it closed: no later step draws
   * it. Each live handle holding a value {@code equals} to it goes. Outside a step it does nothing.
   */
  public void drop(T value) {
    Pool.current().ifPresent(pool -> pool.drop(name, value));
  }

  /**
   * One of the live handles, by a choice among them, the first kept the simplest; with none live, a
   * handle that names nothing, so the step is skipped.
   */
  Handle draw(Source source, Pool pool) {
    var live = pool.live(name);
    var pick = (int) source.choice(Math.max(live.size() - 1, 0));
    return live.isEmpty() ? new Handle(name, 0) : live.get(pick);
  }
}
