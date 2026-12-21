package io.proptastic.internet;

import static io.proptastic.Proptastic.elements;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.internet.Internet.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.Domain;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every value each word draws is in its profile, and a failure shrinks to its simplest. */
class InternetTest {
  /** A host name as RFC 1123 has it: labels of letters, digits and hyphens. */
  private static final Pattern HOST = Pattern.compile("(" + LABEL + "\\.)+" + LABEL);

  /** RFC 5322's dot-atom, then a host name. */
  private static final Pattern EMAIL =
      Pattern.compile(
          "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@" + HOST.pattern());

  /** HTML's valid email address, as the WHATWG standard writes its pattern. */
  private static final Pattern HTML_EMAIL =
      Pattern.compile(
          "[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?"
              + "(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*");

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static <T> List<T> drawn(Domain<T> domain) {
    var drawn = new ArrayList<T>();
    forAll(domain).tries(2_000).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  private static <T> String smallest(Domain<T> domain) {
    return assertThrows(
            PropertyFailure.class,
            () ->
                forAll(domain)
                    .seed(0x5eedL)
                    .check(value -> {
                      throw new AssertionError("fails on " + value);
                    }))
        .input();
  }

  @Test
  void ipAddressesAreBothVersionsAndShrinkToZero() {
    var drawn = drawn(ipAddresses());
    assertThat(drawn).anyMatch(Inet4Address.class::isInstance);
    assertThat(drawn).anyMatch(Inet6Address.class::isInstance);
    assertThat(drawn).anyMatch(InetAddress::isLoopbackAddress);
    assertThat(drawn).anyMatch(InetAddress::isSiteLocalAddress);
    assertThat(drawn)
        .anyMatch(address -> address instanceof Inet6Address && address.getAddress()[10] == -1);
    assertThat(smallest(ipAddresses())).isEqualTo("value = /0.0.0.0");
  }

  @Test
  void domainsAreHostNamesWithinTheirLength() {
    var drawn = drawn(domains());
    assertThat(drawn).allMatch(host -> HOST.matcher(host).matches(), "RFC 1123");
    assertThat(drawn).allMatch(host -> host.length() <= MOST_HOST);
    assertThat(drawn).anyMatch(host -> host.startsWith("xn--"));
    assertThat(drawn)
        .filteredOn(host -> host.contains("xn--"))
        .allMatch(host -> host.equals("xn--bcher-kva.example"), "only the edge's");
    assertThat(drawn).anyMatch(host -> host.contains("-") && !host.startsWith("xn--"));
    assertThat(smallest(domains())).isEqualTo("value = \"a.com\"");
  }

  @Test
  void domainsTakeTheTopLevelDomainsGiven() {
    var drawn = drawn(domains(elements("test", "a".repeat(63))));
    assertThat(drawn).allMatch(host -> host.endsWith(".test") || host.endsWith("a".repeat(63)));
    assertThat(drawn).allMatch(host -> host.length() <= MOST_HOST);
  }

  @Test
  void emailsAreDotAtomsThatHtmlAcceptsToo() {
    var drawn = drawn(emails());
    assertThat(drawn).allMatch(email -> EMAIL.matcher(email).matches(), "RFC 5322 dot-atom");
    assertThat(drawn).allMatch(email -> HTML_EMAIL.matcher(email).matches(), "HTML");
    assertThat(drawn).allMatch(email -> email.length() <= MOST_EMAIL);
    assertThat(drawn).allMatch(email -> email.indexOf('@') <= 64);
    assertThat(drawn).anyMatch(email -> email.substring(0, email.indexOf('@')).contains("."));
    assertThat(smallest(emails())).isEqualTo("value = \"a@a.com\"");
  }

  /**
   * A host of {@code length} characters, from 193 to 253: three labels of 63, then a top-level
   * domain of what's left, so an email at it has room for 61 to 0 characters of local part.
   */
  private static String hostOf(int length) {
    return ("a".repeat(63) + ".").repeat(3) + "b".repeat(length - 192);
  }

  @Test
  void anEmailCutForALongHostIsStillADotAtom() {
    var drawn = drawn(emails(integers().atLeast(193).atMost(MOST_HOST).map(InternetTest::hostOf)));
    assertThat(drawn).allMatch(email -> EMAIL.matcher(email).matches(), "RFC 5322 dot-atom");
    assertThat(drawn).allMatch(email -> HTML_EMAIL.matcher(email).matches(), "HTML");
    assertThat(drawn).allMatch(email -> email.length() <= MOST_EMAIL);
    assertThat(drawn).anyMatch(email -> email.substring(0, email.indexOf('@')).contains("."));
  }

  @Test
  void aLocalPartLeavesRoomForItsHost() {
    var local = "abcdefghij.klmno";
    assertThat(localWithin(local, "a.com")).isEqualTo(local);
    assertThat(localWithin(local, "a".repeat(MOST_EMAIL - 1 - local.length())))
        .as("254 fits")
        .isEqualTo(local);
    assertThat(localWithin(local, "a".repeat(MOST_EMAIL - local.length())))
        .isEqualTo("abcdefghij.klmn");
    assertThat(localWithin(local, "a".repeat(MOST_EMAIL - 1 - 11)))
        .as("no dot at the end")
        .isEqualTo("abcdefghij");
    assertThat(localWithin(local, "a".repeat(MOST_EMAIL))).as("at least one").isEqualTo("a");
  }

  @Test
  void anEmailDropsAHostsLeadingLabelsToFit() {
    var fits = String.join(".", "a".repeat(63), "b".repeat(63), "c".repeat(63), "d".repeat(60));
    assertThat(fits).hasSize(MOST_EMAIL - 2);
    assertThat(hostWithinEmail(fits)).as("252 leaves room for one").isEqualTo(fits);
    var host = String.join(".", "a".repeat(63), "b".repeat(63), "c".repeat(63), "d".repeat(61));
    assertThat(host).hasSize(MOST_HOST);
    assertThat(hostWithinEmail(host)).as("the leading label goes").isEqualTo(host.substring(64));
    var two = "a".repeat(200) + "." + "b".repeat(60);
    assertThat(hostWithinEmail(two)).as("a label stays").isEqualTo(two);
  }

  @Test
  void urlsParseAsTheyAre() {
    var drawn = drawn(urls());
    for (var url : drawn) {
      var parsed = URI.create(url);
      assertThat(parsed.getScheme()).isIn("https", "http");
      assertThat(parsed.getHost()).matches(HOST);
      assertThat(parsed.normalize().toString()).as("no . or .. segment").isEqualTo(url);
      assertThat(parsed.getPort()).isNotIn(parsed.getScheme().equals("https") ? 443 : 80);
      assertThat(parsed.getRawQuery() == null || !parsed.getRawQuery().contains("'")).isTrue();
    }
    assertThat(drawn).anyMatch(url -> URI.create(url).getPort() != -1);
    assertThat(drawn).anyMatch(url -> URI.create(url).getRawFragment() != null);
    assertThat(smallest(urls())).isEqualTo("value = \"https://a.com/\"");
  }
}
