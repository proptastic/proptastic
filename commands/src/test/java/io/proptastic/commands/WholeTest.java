package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The test classes a run runs whole: each changed since the manifest that starts a property. */
class WholeTest {
  private static final FileTime MANIFEST_WRITTEN = FileTime.fromMillis(1_000_000L);
  private static final FileTime CHANGED_SINCE = FileTime.fromMillis(2_000_000L);

  private static void source(Path project, String name, String text, FileTime changed)
      throws IOException {
    var file = project.resolve("src/test/java/demo").resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
    Files.setLastModifiedTime(file, changed);
  }

  @Test
  void aClassThatStartsAPropertyByAnyOfItsWordsIsRunWhole(@TempDir Path project)
      throws IOException {
    var files = project.resolve("build/proptastic");
    Files.createDirectories(files);
    var manifest = files.resolve(Manifest.FILE);
    Files.writeString(manifest, "");
    Files.setLastModifiedTime(manifest, MANIFEST_WRITTEN);
    source(project, "SortTest.java", "forAll(lists(integers())).check(xs -> {});", CHANGED_SINCE);
    source(project, "OrderTest.java", "orderLaws(integers(), ORDER).check();", CHANGED_SINCE);
    source(project, "EqualityTest.java", "equalityLaws(any(Order.class)).check();", CHANGED_SINCE);
    source(project, "PlainTest.java", "assertEquals(2, 1 + 1);", CHANGED_SINCE);
    source(project, "OldTest.java", "orderLaws(integers(), ORDER).check();", MANIFEST_WRITTEN);
    var module = new Module(project, files);
    assertThat(Whole.added(List.of(module), List.of(), true))
        .containsExactly(
            new Whole(module, "demo.EqualityTest", Optional.of("test")),
            new Whole(module, "demo.OrderTest", Optional.of("test")),
            new Whole(module, "demo.SortTest", Optional.of("test")));
  }
}
