package io.proptastic.internet;

import java.net.InetAddress;
import java.util.List;

/** The IP addresses {@link Internet#ipAddresses()} draws as edges, version 4 first. */
final class IpEdges {
  private IpEdges() {}

  /**
   * Unspecified, loopback, broadcast, the private ranges, link-local, shared address space,
   * multicast, then version 6's unspecified, loopback, link-local, documentation, multicast and
   * IPv4-mapped forms.
   */
  static final List<InetAddress> ALL =
      List.of(
          v4(0, 0, 0, 0),
          v4(127, 0, 0, 1),
          v4(255, 255, 255, 255),
          v4(10, 0, 0, 1),
          v4(172, 16, 0, 1),
          v4(192, 168, 0, 1),
          v4(169, 254, 0, 1),
          v4(100, 64, 0, 1),
          v4(224, 0, 0, 1),
          v6(0, 0, 0, 0, 0, 0, 0, 0),
          v6(0, 0, 0, 0, 0, 0, 0, 1),
          v6(0xfe80, 0, 0, 0, 0, 0, 0, 1),
          v6(0x2001, 0xdb8, 0, 0, 0, 0, 0, 1),
          v6(0xff02, 0, 0, 0, 0, 0, 0, 1),
          v6(0, 0, 0, 0, 0, 0xffff, 0x7f00, 1));

  private static InetAddress v4(int a, int b, int c, int d) {
    return Internet.address(new byte[] {(byte) a, (byte) b, (byte) c, (byte) d});
  }

  private static InetAddress v6(int... groups) {
    var bytes = new byte[16];
    for (int i = 0; i < groups.length; i++) {
      bytes[2 * i] = (byte) (groups[i] >>> 8);
      bytes[2 * i + 1] = (byte) groups[i];
    }
    return Internet.address(bytes);
  }
}
