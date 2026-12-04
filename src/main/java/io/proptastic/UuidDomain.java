package io.proptastic;

import java.util.UUID;

/**
 * UUIDs of version 4 and 7, version 4 first, their version and variant set by construction, so no
 * draw is invalid; about one try in five, the nil UUID or the max. A counterexample shrinks toward
 * the one whose drawn bits are all zero, {@code 00000000-0000-4000-8000-000000000000} (decision
 * 82). Version 7's first 48 bits are a time in milliseconds; both versions draw them as bits.
 */
final class UuidDomain extends Domain<UUID> {
  private static final UUID NIL = new UUID(0, 0);
  private static final UUID MAX = new UUID(-1L, -1L);

  /** The drawn bits of the high half: all but the version's 4. */
  private static final long HIGH_BITS = (1L << 60) - 1;

  /** The drawn bits of the low half: all but the variant's 2. */
  private static final long LOW_BITS = (1L << 62) - 1;

  @Override
  String shape() {
    return "uuids";
  }

  @Override
  UUID drawFrom(Source source) {
    // The bits first, then whether an edge takes their place: so the nil UUID's choices are the
    // anchor's and more, and a counterexample shrinks to the anchor, not to the nil UUID.
    long version = source.even(1) == 0 ? 4 : 7;
    long high = source.even(HIGH_BITS);
    long low = source.even(LOW_BITS);
    if (source.edge(DateDomain.EDGE_SHARE)) {
      return source.even(1) == 0 ? NIL : MAX;
    }
    long most = ((high >>> 12) << 16) | (version << 12) | (high & 0xFFF);
    return new UUID(most, Long.MIN_VALUE | low);
  }
}
