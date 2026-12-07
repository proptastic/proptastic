package io.proptastic;

import io.proptastic.core.Choices;

/**
 * Choices drawn as if at random, each lean and draw given in order: so a test says exactly where a
 * draw leans and what it draws after, where a random one only makes it likely. Past the script, a
 * lean picks nothing and a draw is 1, or its bound if that's less: a string goes on to its most.
 */
final class Scripted extends Choices {
  private final int[] leans;
  private final long[] draws;
  private int leant;
  private int drawn;

  Scripted(int[] leans, long... draws) {
    this.leans = leans.clone();
    this.draws = draws.clone();
  }

  @Override
  protected boolean atRandom() {
    return true;
  }

  @Override
  protected int leanAtRandom(double p, int count) {
    return leant < leans.length ? leans[leant++] : -1;
  }

  @Override
  protected long raw(long max, double p) {
    long value = drawn < draws.length ? draws[drawn++] : 1;
    return Long.compareUnsigned(value, max) > 0 ? max : value;
  }
}
