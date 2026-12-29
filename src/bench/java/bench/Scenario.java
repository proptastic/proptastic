package bench;

/** One property timed: whether it fails, and whether it's timed only with {@code --slow}. */
record Scenario(String name, boolean fails, boolean slow, Runnable check) {}
