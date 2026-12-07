package io.proptastic.commands;

import java.util.SplittableRandom;

/**
 * How fuzz's seed is split among its workers (decision 169), the same in every edition: worker
 * {@code i}, from 0, draws each search's seed from a SplitMix64 stream of its own, whose state
 * starts at {@code mix64(seed + (i+1)·γ)}; rounds draw from worker 0's.
 */
final class Split {
  private Split() {}

  /** SplitMix64's γ, the golden ratio's, as {@link SplittableRandom} has it. */
  static final long GAMMA = 0x9e3779b97f4a7c15L;

  /** Worker {@code worker}'s stream of {@code seed}: each {@code nextLong()} a search's seed. */
  static SplittableRandom stream(long seed, int worker) {
    return new SplittableRandom(mix64(seed + (worker + 1L) * GAMMA));
  }

  /** Stafford's variant 13, {@link SplittableRandom}'s own mix. */
  static long mix64(long seed) {
    long mixed = (seed ^ (seed >>> 30)) * 0xbf58476d1ce4e5b9L;
    mixed = (mixed ^ (mixed >>> 27)) * 0x94d049bb133111ebL;
    return mixed ^ (mixed >>> 31);
  }

  /** {@code 0x5eed}: as a failure prints a seed, lower case with no leading zeros. */
  static String hex(long seed) {
    return "0x" + Long.toHexString(seed);
  }
}
