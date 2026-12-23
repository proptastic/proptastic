package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.Proptastic;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.Supplier;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A record in a module that doesn't open its package, so its components can't be read. */
class ClosedRecordTest {
  private static final Show SHOW = Show.anywhere();

  record Nothing() {}

  @TempDir Path dir;
  private Object line = "";

  @SuppressWarnings("rawtypes") // a service is named by its class
  @BeforeEach
  void aRecordOfAClosedModule() throws Exception {
    var module =
        Files.writeString(
            dir.resolve("module-info.java"),
            "module shop { provides java.util.function.Supplier with shop.Line.Maker; }");
    var type =
        Files.writeString(
            Files.createDirectory(dir.resolve("shop")).resolve("Line.java"),
            """
            package shop;
            public record Line(int quantity) {
              public static class Maker implements java.util.function.Supplier<Line> {
                public Line get() { return new Line(42); }
              }
            }
            """);
    var out = dir.resolve("out");
    var compiled =
        ToolProvider.getSystemJavaCompiler()
            .run(null, null, null, "-d", out.toString(), module.toString(), type.toString());
    assertThat(compiled).isZero();
    var boot = ModuleLayer.boot();
    var found =
        boot.configuration().resolve(ModuleFinder.of(out), ModuleFinder.of(), Set.of("shop"));
    var layer = boot.defineModulesWithOneLoader(found, ClassLoader.getSystemClassLoader());
    line =
        ServiceLoader.load(layer, Supplier.class).stream()
            .filter(maker -> maker.type().getModule().getName().equals("shop"))
            .findFirst()
            .orElseThrow()
            .get()
            .get();
  }

  @Test
  void itsShownByItsToString() {
    assertThat(SHOW.value(line)).isEqualTo("Line[quantity=42]");
  }

  @Test
  void itsShapeIsLeftOut() {
    assertThat(SHOW.recordShapes(new Object[] {List.of(line)})).isEmpty();
  }

  @Test
  void drawingItSaysWhatToAdd() {
    assertThatThrownBy(() -> Proptastic.any(line.getClass()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Add `opens shop;` to its module-info.java");
  }

  @Test
  void aRecordWithNoComponentsHasNoneToOpen() {
    // mutastic runs a renamed copy of this class, whose name is in the middle
    assertThat(SHOW.value(new Nothing())).startsWith("new ").endsWith(".Nothing()");
  }
}
