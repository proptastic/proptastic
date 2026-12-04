package io.proptastic.commands;

import java.util.Locale;

/**
 * Why a command couldn't do what it was asked: a code from the contract's {@code errors}, the
 * words a person reads, and the exit the code has, as the CLI raises them.
 */
public final class Failure extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** The kinds of failure the commands raise, each with the exit the contract gives it. */
  public enum Code {
    OPTION_VALUE(2),
    UNKNOWN_ID(2),
    NO_DIRECTORY(2),
    NO_PROJECT(2),
    DISK(2),
    OTHER(2),
    INTERNAL(4),
    UNKNOWN_PROPERTY(2),
    NO_PROPERTY_AT(2),
    UNKNOWN_OUTCOME(2),
    FIXED_SEED(2),
    HOST_FAILED(3),
    FAILED_BEFORE_SEARCH(3),
    INPUT_HUNG(3),
    NOT_PROPOSED(1),
    NOT_THERE(1),
    PIN_REFUSED(1),
    PIN_NOT_COMPILING(1),
    CI_REFUSED(1);

    private final int exit;

    Code(int exit) {
      this.exit = exit;
    }

    /** As the errors page and the events write it: {@code no-project}. */
    public String spelled() {
      return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public int exit() {
      return exit;
    }

    /** A failure of this kind, saying {@code said}. */
    public Failure with(String said) {
      return new Failure(this, said);
    }
  }

  private final Code code;

  private Failure(Code code, String said) {
    super(said);
    this.code = code;
  }

  public Code code() {
    return code;
  }

  /** The words a person reads, after {@code proptastic: }. */
  public String said() {
    return String.valueOf(getMessage());
  }
}
