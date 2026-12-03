package drawing;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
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
