package drawing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/concepts/how-values-are-drawn.mdx: strings a regular expression matches, and what a failure shows. */
class SkuTest {
  /** A stock-keeping unit, three letters and four digits, read and written back. */
  record Sku(String letters, int number) {
    static Sku parse(String text) {
      return new Sku(text.substring(0, 3), Integer.parseInt(text.substring(4)));
    }

    String text() {
      return letters + "-" + number;
    }
  }

  // snippet: skus
  static Domain<String> skus() {
    return strings().matching("[A-Z]{3}-[0-9]{4}");
  }

  // end snippet

  @Tag("failing")
  // snippet: sku-round-trip
  @Test
  void aSkuReadsBackAsWritten() {
    forAll(skus()).check(sku -> assertEquals(sku, Sku.parse(sku).text()));
  }
  // end snippet
}
