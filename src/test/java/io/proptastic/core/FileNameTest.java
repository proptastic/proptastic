package io.proptastic.core;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.strings;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A name made from a property's id is safe on every system and no other property's (decision 90).
 */
class FileNameTest {
  private static final Set<String> DEVICES =
      Set.of("CON", "PRN", "AUX", "NUL", "COM1", "COM9", "LPT0", "LPT9");

  @Test
  void aNameIsSafeOnEverySystem() {
    forAll(strings())
        .example("con.Device#check()")
        .example(".config#loads()")
        .example("-rf#removes()")
        .example("../../etc/passwd#x()")
        .example("")
        .check(
            id -> {
              var name = FileName.of(id) + ".txt";
              assertThat(name)
                  .matches("[A-Za-z0-9_][A-Za-z0-9._-]*-[0-9a-f]{8}\\.txt")
                  .hasSizeLessThanOrEqualTo(FileName.LONGEST + 14);
              var stem = name.substring(0, name.indexOf('.')).toUpperCase(Locale.ROOT);
              assertThat(DEVICES).doesNotContain(stem);
            });
  }

  @Test
  void namesDifferWhereIdsDoEvenIgnoringCase() {
    forAll(strings(), strings())
        .example("Foo#a b()", "Foo#a_b()")
        .example("com.example.Foo#check()", "com.example.foo#check()")
        .check(
            (one, other) -> {
              if (!one.equals(other)) {
                assertThat(FileName.of(one).toLowerCase(Locale.ROOT))
                    .isNotEqualTo(FileName.of(other).toLowerCase(Locale.ROOT));
              }
            });
  }

  @Test
  void aLongIdKeepsItsEnd() {
    var id = "com.example." + "a".repeat(200) + ".SettlementTest#settles()";
    assertThat(FileName.of(id)).startsWith("a".repeat(55) + ".SettlementTest_settles__-");
  }
}
