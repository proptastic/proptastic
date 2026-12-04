package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** proptastic-rs's corpus tests: an entry's file, its directory's name, and replay order. */
class CorpusFilesTest {
  @Test
  void anEntryIsReadFromItsFile() {
    var text = "proptastic.corpus/v1\nchoices=1/1 124/255 0/1\ndomain=3f1c\ninput=a\\nb\n";
    var entry = CorpusFiles.entry("246d", text).orElseThrow();
    assertThat(entry.choices().size()).isEqualTo(3);
    assertThat(entry.input()).isEqualTo("a\nb");
    assertThat(entry.staleUnder("3f1c")).isFalse();
    assertThat(entry.staleUnder("0000")).isTrue();
    var bare = CorpusFiles.entry("x", "choices=\n").orElseThrow();
    assertThat(bare.domain()).isEmpty();
    assertThat(bare.input()).isEmpty();
    assertThat(CorpusFiles.entry("x", "domain=1\n")).isEmpty();
    assertThat(CorpusFiles.entry("x", "choices=a\n")).isEmpty();
    assertThat(CorpusFiles.entry("x", "choices= 0/1\n")).isEmpty();
    var crlf = CorpusFiles.entry("x", "choices=0/1\r\ndomain=3f1c\r\n").orElseThrow();
    assertThat(crlf.choices().text()).isEqualTo("0/1");
    assertThat(crlf.domain()).isEqualTo("3f1c");
  }

  @Test
  void aDirectoryIsNamedByItsKey() {
    assertThat(CorpusFiles.dir(Path.of("c"), "com.example.A#b(int)"))
        .isEqualTo(Path.of("c/com.example.A_b_int_-5561a283"));
  }

  @Test
  void entriesComeShortestFirstThenSmallest(@TempDir Path root) throws Exception {
    var kept = root.resolve("id.k");
    Files.createDirectories(kept);
    var entries =
        Map.of(
            "a",
            "5/9",
            "b",
            "1/9 1/9",
            "c",
            "2/9",
            "d",
            "2/9",
            "e",
            "18446744073709551615/18446744073709551615");
    for (var entry : entries.entrySet()) {
      Files.writeString(
          kept.resolve(entry.getKey() + ".txt"), "choices=" + entry.getValue() + "\n");
    }
    Files.writeString(kept.resolve("half.txt"), "proptastic.corpus/v1\n");
    Files.writeString(kept.resolve("f.tmp"), "choices=0/1\n");
    Files.writeString(root.resolve("stray.txt"), "");
    var read = CorpusFiles.read(root);
    assertThat(read).hasSize(1);
    assertThat(read.get(0).property()).isEmpty();
    assertThat(read.get(0).entries())
        .extracting(CorpusFiles.Entry::hash)
        .containsExactly("c", "d", "a", "e", "b");
    var notADirectory = root.resolve("stray.txt");
    assertThat(CorpusFiles.read(root.resolve("none"))).isEmpty();
    assertThatThrownBy(() -> CorpusFiles.read(notADirectory)).isInstanceOf(Failure.class);
  }
}
