package docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The command's installers, which docs.proptastic.io serves at {@code /install.sh} and {@code
 * /install.ps1} (and proptastic.io redirects to), are proptastic-rs's {@code scripts/install.sh}
 * and {@code scripts/install.ps1} at the commit {@code docs/src/data/cli/pin.json} names, where
 * proptastic-rs's tests and release workflow run them: each copy in {@code docs/public} is the file
 * the pin names, so the site never serves an installer no one ran. scripts/pin-cli.sh writes both.
 * Every setting they read is on the Install page.
 */
class InstallersTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** {@code PROPTASTIC_HOME}: a setting an installer reads. */
  private static final Pattern SETTING = Pattern.compile("PROPTASTIC_[A-Z_]+");

  @Test
  void eachServedInstallerIsTheFileThePinNames() throws IOException, NoSuchAlgorithmException {
    var served = pin().get("served");
    var at = new ArrayList<String>();
    for (var installer : served) {
      var name = installer.get("at").asString();
      at.add(name);
      var copy = Files.readAllBytes(setting("docs.public").resolve(name));
      var sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(copy));
      assertThat(sum)
          .as("docs/public/%s isn't the file pin.json names: scripts/pin-cli.sh", name)
          .isEqualTo(installer.get("sha256").asString());
      assertThat(installer.get("path").asString()).isEqualTo("scripts/" + name);
    }
    assertThat(at).containsExactly("install.sh", "install.ps1");
  }

  @Test
  void everySettingTheInstallersReadIsOnTheInstallPage() throws IOException {
    var page = Files.readString(setting("docs.dir").resolve("getting-started/install.mdx"));
    var missing = new ArrayList<String>();
    for (var name : new String[] {"install.sh", "install.ps1"}) {
      var read = SETTING.matcher(Files.readString(setting("docs.public").resolve(name)));
      while (read.find()) {
        if (!page.contains("`" + read.group() + "`")) {
          missing.add(name + ": " + read.group());
        }
      }
    }
    assertThat(missing)
        .as("settings the installers read that the Install page doesn't name")
        .isEmpty();
  }

  private static JsonNode pin() throws IOException {
    return JSON.readTree(Files.readString(setting("docs.cli").resolve("pin.json")));
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
