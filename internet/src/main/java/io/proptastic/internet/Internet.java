package io.proptastic.internet;

import static io.proptastic.Proptastic.domain;
import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static io.proptastic.Proptastic.oneOf;
import static io.proptastic.Proptastic.optionals;
import static io.proptastic.Proptastic.strings;
import static io.proptastic.bounds.Bounds.atMost;

import io.proptastic.Domain;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/// The internet module (decision 94): IP addresses, host names, emails and URLs. Each is drawn by
/// construction in the profile its word names, so every value, and every value a failure shrinks
/// to, is in it. The words are provisional: a profile may change in a minor release (decision 83).
///
/// ```java
/// forAll(emails()).check(email -> assertTrue(email.length() <= 254));
/// ```
public final class Internet {
  private Internet() {}

  /// The top-level domains [#domains()] draws under: common ones, and the reserved one.
  static final List<String> TOP_LEVEL = List.of("com", "org", "net", "io", "dev", "example");

  /// A host name's label: letters, digits and hyphens, 1 to 63, no hyphen at either end.
  static final String LABEL = "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?";

  /// The most characters a host name has, without its trailing dot.
  static final int MOST_HOST = 253;

  /// An email's local part: RFC 5322's dot-atom, up to three atoms of up to 16 characters.
  static final String LOCAL =
      "[a-z0-9!#$%&'*+/=?^_`{|}~-]{1,16}(\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]{1,16}){0,2}";

  /// The most characters an email has, as a forward or reverse path allows.
  static final int MOST_EMAIL = 254;

  /// A URL's path segment: unreserved and sub-delimiters, `:` and `@`, never `.` or `..`.
  static final String SEGMENT = "[A-Za-z0-9_~!$&'()*+,;=:@-][A-Za-z0-9._~!$&'()*+,;=:@-]{0,11}";

  /// A URL's query: as a segment's characters, `/` and `?`, but `'`, which a parser escapes.
  static final String QUERY = "[A-Za-z0-9._~!$&()*+,;=:@/?-]{0,16}";

  /// A URL's fragment: as a query's, and `'`.
  static final String FRAGMENT = "[A-Za-z0-9._~!$&'()*+,;=:@/?-]{0,16}";

  /// IP addresses, `InetAddress`es: version 4 first, then version 6, each address's parts drawn as
  /// numbers. Edges include loopback, the private, link-local, shared and multicast ranges, the
  /// documentation range and an IPv4-mapped IPv6 address. A counterexample shrinks toward 0.0.0.0.
  ///
  /// ```java
  /// forAll(ipAddresses())
  ///     .check(address -> assertTrue(Set.of(4, 16).contains(address.getAddress().length)));
  /// ```
  public static Domain<InetAddress> ipAddresses() {
    var part = integers().atLeast(0).atMost(255);
    var group = integers().atLeast(0).atMost(65_535);
    Domain<InetAddress> v4 =
        domain(source -> {
          var address = new byte[4];
          for (int i = 0; i < address.length; i++) {
            address[i] = (byte) (int) source.draw(part);
          }
          return address(address);
        });
    Domain<InetAddress> v6 =
        domain(source -> {
          var address = new byte[16];
          for (int i = 0; i < address.length; i += 2) {
            int drawn = source.draw(group);
            address[i] = (byte) (drawn >>> 8);
            address[i + 1] = (byte) drawn;
          }
          return address(address);
        });
    return oneOf(v4, v6).edges(IpEdges.ALL);
  }

  /// Host names, RFC 1123's: one to three labels of letters, digits and hyphens, then a top-level
  /// domain, `com`, `org`, `net`, `io`, `dev` or the reserved `example`, at most 253 characters,
  /// lower case. Edges include a 63-character label, a label of digits only and an
  /// internationalized name's `xn--` form. A counterexample shrinks toward `a.com`.
  ///
  /// ```java
  /// forAll(domains()).check(host -> assertTrue(host.length() <= 253));
  /// ```
  public static Domain<String> domains() {
    return domains(elements(TOP_LEVEL))
        .edges("0.com", "a-b.com", "xn--bcher-kva.example", "a".repeat(63) + ".com", "a.b.c.org");
  }

  /// Host names as [#domains()] draws them, under the top-level domains `topLevel` draws:
  /// `domains(elements("test"))`.
  public static Domain<String> domains(Domain<String> topLevel) {
    Objects.requireNonNull(topLevel);
    var labels = lists(strings().matching(LABEL)).ofSize(atMost(3));
    return domain(source -> {
      var drawn = new ArrayList<String>();
      for (var label : source.draw(labels)) {
        // xn-- marks an internationalized name, which a drawn label isn't: a parser checks it
        drawn.add(label.startsWith("xn--") ? "xa" + label.substring(2) : label);
      }
      if (drawn.isEmpty()) {
        drawn.add("a");
      }
      drawn.add(source.draw(topLevel));
      return within(drawn, MOST_HOST);
    });
  }

  /// `labels` joined by dots, its leading labels dropped while it's longer than `most` and more
  /// than one label stands before the top-level domain's.
  static String within(List<String> labels, int most) {
    var kept = new ArrayList<>(labels);
    while (String.join(".", kept).length() > most && kept.size() > 2) {
      kept.remove(0);
    }
    return String.join(".", kept);
  }

  /// Email addresses that RFC 5322's dot-atom and HTML's valid email address both accept: a local
  /// part of letters, digits and `` !#$%&'*+/=?^_`{|}~- `` in up to three atoms between dots, then
  /// `@` and a host name as [#domains()] draws it. No quoted local part, comment or address
  /// literal, which many validators refuse. At most 254 characters. A counterexample shrinks toward
  /// `a@a.com`.
  ///
  /// ```java
  /// forAll(emails()).check(email -> assertTrue(email.indexOf('@') > 0));
  /// ```
  public static Domain<String> emails() {
    return emails(domains())
        .edges(
            "a+tag@example.com",
            "first.last@example.com",
            "!#$%&'*+/=?^_`{|}~-@example.com",
            "0@a.io");
  }

  /// Email addresses as [#emails()] draws them, at hosts `hosts` draws. A host too long to leave
  /// room for one character of local part loses leading labels, as [#domains(Domain)] drops them,
  /// so the email stays within 254 characters.
  public static Domain<String> emails(Domain<String> hosts) {
    Objects.requireNonNull(hosts);
    var local = strings().matching(LOCAL);
    return domain(source -> {
      var name = source.draw(local);
      var host = hostWithinEmail(source.draw(hosts));
      return localWithin(name, host) + "@" + host;
    });
  }

  /// `host`, its leading labels dropped as [#domains(Domain)] drops them, until an email at it has
  /// room for `@` and one character of local part.
  static String hostWithinEmail(String host) {
    return within(List.of(host.split("\\.", -1)), MOST_EMAIL - 2);
  }

  /// As much of `local` as leaves room for `@` and `host` in an email, but at least its first
  /// character, and never ending in a dot, which ends no dot-atom.
  static String localWithin(String local, String host) {
    int room = Math.max(1, MOST_EMAIL - 1 - host.length());
    int end = Math.min(room, local.length());
    while (local.charAt(end - 1) == '.') {
      end--;
    }
    return local.substring(0, end);
  }

  /// Absolute `https` and `http` URLs in RFC 3986's form that a WHATWG URL parser leaves as they
  /// are: a host as [#domains()] draws it, a port only when it isn't the scheme's own, a path of up
  /// to three segments, never `.` or `..`, then an optional query and fragment. A counterexample
  /// shrinks toward `https://a.com/`.
  ///
  /// ```java
  /// forAll(urls()).check(url -> assertEquals(url, URI.create(url).toString()));
  /// ```
  public static Domain<String> urls() {
    return urls(domains());
  }

  /// URLs as [#urls()] draws them, at hosts `hosts` draws.
  public static Domain<String> urls(Domain<String> hosts) {
    Objects.requireNonNull(hosts);
    var schemes = elements("https", "http");
    var ports = optionals(integers().atLeast(1).atMost(65_534));
    var path = lists(strings().matching(SEGMENT)).ofSize(atMost(3));
    var query = optionals(strings().matching(QUERY));
    var fragment = optionals(strings().matching(FRAGMENT));
    return domain(source -> {
      var scheme = source.draw(schemes);
      var url = new StringBuilder(scheme).append("://").append(source.draw(hosts));
      source
          .draw(ports)
          .ifPresent(port -> {
            int own = scheme.equals("https") ? 443 : 80;
            url.append(':').append(port >= own ? port + 1 : port);
          });
      url.append('/').append(String.join("/", source.draw(path)));
      source.draw(query).ifPresent(text -> url.append('?').append(text));
      source.draw(fragment).ifPresent(text -> url.append('#').append(text));
      return url.toString();
    });
  }

  /// The address `bytes` are: 4 for version 4, 16 for version 6, kept as version 6.
  static InetAddress address(byte[] bytes) {
    try {
      // getByAddress would make an IPv4-mapped IPv6 address an IPv4 one
      return bytes.length == 16
          ? Inet6Address.getByAddress(null, bytes, -1)
          : InetAddress.getByAddress(bytes);
    } catch (UnknownHostException impossible) {
      // only for a length other than 4 or 16
      throw new IllegalArgumentException(impossible);
    }
  }
}
