package drawing;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.Domain;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/domains.mdx and docs/concepts/health-checks.mdx: the checks a run can fail. */
class HealthTest {
  static Domain<Integer> roundLotsByFilter() {
    return integers().atLeast(1).atMost(10_000).filter(quantity -> quantity % 100 == 0);
  }

  @Tag("failing")
  // snippet: health-round-lots
  @Test
  void aRoundLotIsAWholeNumberOfHundreds() {
    forAll(roundLotsByFilter()).check(lot -> assertEquals(0, lot % 100));
  }

  // end snippet

  // snippet: health-allowed
  @Test
  void aRoundLotByFilterIsAWholeNumberOfHundreds() {
    forAll(roundLotsByFilter())
        .allow("filter", "this page shows the filter's cost")
        .check(lot -> assertEquals(0, lot % 100));
  }

  // end snippet

  @Tag("failing")
  // snippet: health-large
  @Test
  void aDocumentSurvivesARoundTrip() {
    forAll(strings().ofLength(atLeast(11_000)))
        .check(text -> assertEquals(text, Document.parse(Document.format(text))));
  }

  // end snippet

  // DocsTest runs it, and holds what it warns of to the page's warns block
  @Tag("warns")
  // snippet: health-slow
  @Test
  void aCredentialMatchesItsPassword() {
    forAll(strings().ofLength(atMost(20)).map(Credential::of))
        .check(stored -> assertTrue(stored.matches(stored.password())));
  }

  // end snippet

  // snippet: health-slow-fixed
  @Test
  void aPasswordMatchesItsCredential() {
    forAll(strings().ofLength(atMost(20)))
        .check(password -> assertTrue(Credential.of(password).matches(password)));
  }

  // end snippet

  /**
   * A password as a login keeps it: salted, then stretched by PBKDF2 over enough rounds that each
   * guess costs an attacker time, and so costs a draw time too. It keeps the password only so the
   * page's first property can check against it.
   */
  static final class Credential {
    /** Enough rounds that drawing 100 takes about 2 s on an M2, so over 1 s on fast CI too. */
    private static final int ROUNDS = 20_000;

    private static final SecureRandom SALTS = new SecureRandom();

    private final String password;
    private final byte[] salt;
    private final byte[] hash;

    private Credential(String password, byte[] salt) {
      this.password = password;
      this.salt = salt;
      this.hash = stretched(password, salt);
    }

    static Credential of(String password) {
      var salt = new byte[16];
      SALTS.nextBytes(salt);
      return new Credential(password, salt);
    }

    String password() {
      return password;
    }

    boolean matches(String attempt) {
      return MessageDigest.isEqual(hash, stretched(attempt, salt));
    }

    @Override
    public String toString() {
      return "Credential[" + password + "]";
    }

    private static byte[] stretched(String password, byte[] salt) {
      var spec = new PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256);
      try {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .getEncoded();
      } catch (GeneralSecurityException unavailable) {
        throw new IllegalStateException(unavailable);
      } finally {
        spec.clearPassword();
      }
    }
  }

  /** A document format, which this page only needs to round-trip. */
  static final class Document {
    private Document() {}

    static String format(String text) {
      return "<doc>" + text + "</doc>";
    }

    static String parse(String formatted) {
      return formatted.substring("<doc>".length(), formatted.length() - "</doc>".length());
    }
  }
}
