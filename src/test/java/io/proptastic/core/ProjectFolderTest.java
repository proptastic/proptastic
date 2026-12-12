package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The first time proptastic makes {@code .proptastic/}, it writes a {@code .gitignore} there
 * leaving out {@code fuzz/} and {@code corpus/}, and never touches one already there (decisions 97,
 * 175).
 */
class ProjectFolderTest {
  @TempDir Path project;

  @Test
  void makingTheFolderWritesTheGitignore() throws Exception {
    var corpus = project.resolve(".proptastic/corpus/a-1234abcd");
    ProjectFolder.createDirectories(corpus);
    assertThat(corpus).isDirectory();
    var ignore = project.resolve(".proptastic/.gitignore");
    assertThat(Files.readString(ignore, StandardCharsets.UTF_8))
        .isEqualTo(ProjectFolder.GITIGNORE)
        .contains("\nfuzz/\n", "\ncorpus/\n")
        .doesNotContain("proposals.yaml\n");
  }

  @Test
  void aGitignoreAlreadyThereIsNeverTouched() throws Exception {
    var home = Files.createDirectories(project.resolve(".proptastic"));
    Files.writeString(home.resolve(".gitignore"), "corpus/\n", StandardCharsets.UTF_8);
    ProjectFolder.createDirectories(home.resolve("fuzz/x"));
    assertThat(Files.readString(home.resolve(".gitignore"), StandardCharsets.UTF_8))
        .isEqualTo("corpus/\n");
  }

  @Test
  void aFolderThereAlreadyGetsNoneLater() throws Exception {
    var home = Files.createDirectories(project.resolve(".proptastic"));
    ProjectFolder.createDirectories(home.resolve("corpus/x"));
    assertThat(home.resolve(".gitignore")).doesNotExist();
  }

  @Test
  void aFolderElsewhereGetsNone() throws Exception {
    var elsewhere = project.resolve("my-corpus/x");
    ProjectFolder.createDirectories(elsewhere);
    assertThat(elsewhere).isDirectory();
    try (var files = Files.walk(project)) {
      assertThat(files.filter(file -> file.endsWith(".gitignore"))).isEmpty();
    }
  }

  @Test
  void theCorpusWritesItWhenItMakesTheFolder() throws Exception {
    var corpus = Corpus.of(project.resolve(".proptastic/corpus"), "id.a");
    corpus.describe("id.a", "0123456789abcdef", "integers");
    assertThat(project.resolve(".proptastic/.gitignore")).exists();
  }
}
