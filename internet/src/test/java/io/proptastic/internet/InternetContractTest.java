package io.proptastic.internet;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The internet module is what the contract says (decision 92): its words are this jar's public
 * methods, each provisional, and its top-level domains and edges are the contract's.
 */
class InternetContractTest {
  private static final JsonNode CONTRACT =
      new ObjectMapper().readTree(Path.of(System.getProperty("contract")).toFile());

  private static List<String> texts(JsonNode array) {
    return array.valueStream().map(JsonNode::asString).toList();
  }

  @Test
  void theWordsAreThisJarsAndProvisional() {
    var words = new TreeSet<String>();
    for (var word : CONTRACT.get("words").values()) {
      if (word.has("module") && word.get("module").asString().equals("internet")) {
        words.add(word.get("word").asString());
        assertThat(word.get("status").asString()).as("%s", word).isEqualTo("provisional");
      }
    }
    Set<String> methods = new TreeSet<>();
    for (Method method : Internet.class.getDeclaredMethods()) {
      if (Modifier.isPublic(method.getModifiers())) {
        methods.add(method.getName());
      }
    }
    assertThat(methods).isEqualTo(words);
  }

  @Test
  void theTopLevelDomainsAndEdgesAreTheContracts() {
    var internet = CONTRACT.get("internet");
    assertThat(Internet.TOP_LEVEL).containsExactlyElementsOf(texts(internet.get("topLevel")));
    var edges = texts(internet.get("ipEdges")).stream().map(InternetContractTest::address).toList();
    assertThat(IpEdges.ALL).containsExactlyElementsOf(edges);
    assertThat(IpEdges.ALL.get(IpEdges.ALL.size() - 1)).isInstanceOf(java.net.Inet6Address.class);
  }

  /** The address {@code text} names; an IPv4-mapped one stays version 6, as the jar keeps it. */
  private static InetAddress address(String text) {
    try {
      var bytes = InetAddress.getByName(text).getAddress();
      if (text.contains(":") && bytes.length == 4) {
        var mapped = new byte[16];
        mapped[10] = (byte) 0xff;
        mapped[11] = (byte) 0xff;
        System.arraycopy(bytes, 0, mapped, 12, 4);
        bytes = mapped;
      }
      return Internet.address(bytes);
    } catch (java.net.UnknownHostException e) {
      throw new IllegalArgumentException(text, e);
    }
  }
}
