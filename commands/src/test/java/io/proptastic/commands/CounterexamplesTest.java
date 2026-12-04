package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** proptastic-rs's counterexample tests: what's read, and what's refused with the same words. */
class CounterexamplesTest {
  private static Counterexamples.Saved parsed(String text) {
    return Counterexamples.parse(text, Path.of("c.txt"));
  }

  @Test
  void aCounterexampleIsReadWithItsIdSeedAndChoices() {
    var saved = parsed("id=cd0f159a6\r\nseed=-1\r\nchoices=199/4294967295\r\n");
    assertThat(saved.id()).contains("cd0f159a6");
    assertThat(saved.seed()).isEqualTo(-1L);
    assertThat(saved.seedText()).isEqualTo("0xffffffffffffffff");
    assertThat(saved.choices().text()).isEqualTo("199/4294967295");
    assertThat(saved.idFor("renamed#since()")).isEqualTo("cd0f159a6");
  }

  @Test
  void aLineItDoesntKnowIsSkippedAndALoneLineEndIsRead() {
    var saved = parsed("later=1\nid=cd0f159a6\nseed=-9223372036854775808\nchoices=0/1");
    assertThat(saved.seed()).isEqualTo(Long.MIN_VALUE);
    assertThat(saved.seedText()).isEqualTo("0x8000000000000000");
    assertThat(saved.choices().text()).isEqualTo("0/1");
  }

  @Test
  void aFileFromBeforeIdsGetsTheIdTheLibraryWouldHaveWritten() {
    var saved = parsed("seed=18446744073709551615\nchoices=199/4294967295\n");
    assertThat(saved.id()).isEmpty();
    assertThat(saved.seed()).isEqualTo(-1L);
    assertThat(saved.idFor("com.example.SortProperties#smallNumbersOnly()")).isEqualTo("cd0f159a6");
  }

  @Test
  void whatIsntACounterexampleIsSaid() {
    assertThatThrownBy(() -> parsed("seed=1\n"))
        .hasMessage("isn't a counterexample: it needs a seed= and a choices= line");
    assertThatThrownBy(() -> parsed("id=c12\nseed=1\nchoices=\n"))
        .hasMessage("`id=c12` isn't a counterexample's id, a c and eight lower-case hex digits");
    for (var id : List.of("C4F1A2B9E", "c4F1a2b9e", " c4f1a2b9e", "c4f1a2b9e ", "c4f1a2b9", "")) {
      assertThatThrownBy(() -> parsed("id=" + id + "\nseed=1\nchoices=\n"))
          .as(id)
          .hasMessageContaining("isn't a counterexample's id");
    }
    assertThatThrownBy(() -> parsed("format=2\nid=c4f1a2b9e\nseed=1\nchoices=0/1\n"))
        .hasMessage(
            "`format=2` is a later form of a counterexample's file than this proptastic reads");
    assertThatThrownBy(() -> parsed("seed=+1\nchoices=\n")).hasMessageContaining("isn't a seed");
    assertThatThrownBy(() -> parsed("seed=-\nchoices=\n")).hasMessageContaining("isn't a seed");
    assertThatThrownBy(() -> parsed("seed=18446744073709551616\nchoices=\n"))
        .hasMessageContaining("isn't a seed");
    assertThatThrownBy(() -> parsed("seed=1\nchoices= 0/1\n"))
        .hasMessageContaining("a space too many");
    assertThatThrownBy(() -> parsed("seed=0x1\nchoices=\n"))
        .hasMessage("`seed=0x1` isn't a seed, a 64-bit number");
    assertThatThrownBy(() -> parsed("seed=1\nchoices=x\n")).hasMessageContaining("isn't a choice");
  }

  @Test
  void counterexamplesAreReadFromTheirFiles(@TempDir Path dir) throws Exception {
    assertThat(Counterexamples.readAll(dir).saved()).isEmpty();
    assertThat(Counterexamples.read(dir, "a.B#c()")).isEmpty();
    var file = Counterexamples.file(dir, "a.B#c()");
    assertThat(file).isEqualTo(dir.resolve("counterexamples/a.B_c__-934498b3.txt"));
    Files.createDirectories(file.getParent());
    Files.writeString(file, "seed=1\nchoices=1/1\n");
    Files.writeString(dir.resolve("counterexamples/a.lock"), "");
    assertThat(Counterexamples.read(dir, "a.B#c()").orElseThrow().file()).isEqualTo(file);
    assertThat(Counterexamples.readAll(dir).saved()).hasSize(1);
    var broken = dir.resolve("counterexamples/broken.txt");
    Files.writeString(broken, "seed=1\n");
    var found = Counterexamples.readAll(dir);
    assertThat(found.saved()).hasSize(1);
    assertThat(found.refused()).hasSize(1);
    assertThat(found.refused().get(0).file()).isEqualTo(broken);
    assertThat(found.refused().get(0))
        .hasToString(broken + ": isn't a counterexample: it needs a seed= and a choices= line");
    Files.write(dir.resolve("counterexamples/not-text.txt"), new byte[] {(byte) 0xff, (byte) 0xfe});
    assertThat(Counterexamples.readAll(dir).refused()).hasSize(2);
    Files.writeString(file, "");
    assertThatThrownBy(() -> Counterexamples.read(dir, "a.B#c()"))
        .isInstanceOf(Failure.class)
        .hasMessageStartingWith("couldn't read " + file + ": ");
    var notADirectory = dir.resolve("file");
    Files.writeString(notADirectory, "a file where the directory should be");
    assertThatThrownBy(() -> Counterexamples.readAll(notADirectory)).isInstanceOf(Failure.class);
  }
}
