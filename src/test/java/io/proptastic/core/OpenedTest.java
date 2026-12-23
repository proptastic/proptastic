package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OpenedTest {
  private record Line(int quantity) {}

  @Test
  void aTestsOwnRecordIsOpened() throws ReflectiveOperationException {
    var constructor = Line.class.getDeclaredConstructor(int.class);

    Opened.open(constructor, Line.class);

    assertThat(constructor.newInstance(42)).isEqualTo(new Line(42));
  }

  @Test
  void aModuleThatDoesntOpenItsPackageIsToldWhatToAdd() throws ReflectiveOperationException {
    var value = String.class.getDeclaredField("value");

    assertThatThrownBy(() -> Opened.open(value, String.class))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "proptastic can't reach into String: its module, java.base, doesn't open its package."
                + " Add `opens java.lang;` to its module-info.java");
  }

  @Test
  void itsOpenedToProptasticAloneWhenThatsAModuleToo() {
    assertThat(Opened.refused(String.class, Object.class.getModule()))
        .endsWith("Add `opens java.lang to java.base;` to its module-info.java");
  }
}
