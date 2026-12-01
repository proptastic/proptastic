package io.proptastic.tla;

/** A spec proptastic can't add a history variable to, and why. */
public final class NotFollowable extends IllegalArgumentException {
  private static final long serialVersionUID = 1L;

  NotFollowable(String why) {
    super(why);
  }
}
