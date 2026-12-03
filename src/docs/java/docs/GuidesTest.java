package docs;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Guides;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * What proptastic prints points at the docs site: each address it prints is a page the site has,
 * on the address the site is built for.
 */
class GuidesTest {
  @Test
  void theHowSureLinePointsAtAPageTheSiteHas() {
    var page = URI.create(Guides.HOW_SURE).getPath().replaceAll("^/|/$", "");
    var pages = setting("docs.dir");
    assertTrue(
        Files.exists(pages.resolve(page + ".mdx")) || Files.exists(pages.resolve(page + ".md")),
        Guides.HOW_SURE + " names no page under " + pages);
  }

  @Test
  void theSiteIsBuiltForTheAddressTheLinePrints() throws IOException {
    var address = URI.create(Guides.HOW_SURE);
    var site = address.getScheme() + "://" + address.getHost();
    var config = Files.readString(setting("docs.dir").resolve("../../../astro.config.mjs"));
    assertTrue(config.contains("?? '" + site + "'"), "astro.config.mjs's site isn't " + site);
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
