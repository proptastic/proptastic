package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests that two classes inherit: each run's id is its own class's (decision 214). */
abstract class InheritedTests {
  private void namesThisClass(Caller caller, String signature) {
    assertThat(caller.id()).isEqualTo(getClass().getName() + "#" + signature);
    assertThat(caller.property()).startsWith(getClass().getSimpleName() + "#");
    // what finds its source, and its frames on a failure's stack, is still where it's written
    assertThat(caller.type()).isEqualTo(InheritedTests.class);
  }

  @Test
  void aTest() {
    namesThisClass(Caller.find(), "aTest()");
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void aCase(int number) {
    namesThisClass(Caller.find(), "aCase(int)");
  }

  @TestFactory
  Stream<DynamicTest> aFactory() {
    namesThisClass(Caller.find(), "aFactory()");
    return Stream.of();
  }

  /** JUnit runs it on a thread of its own. */
  @Test
  @Timeout(value = 1, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
  void aTestOnATimeoutsThread() {
    namesThisClass(Caller.find(), "aTestOnATimeoutsThread()");
  }

  @Test
  void aWordLeftByAnotherTestNamesNothing() {
    RunningTest.started(String.class.getName());
    assertThat(Caller.find().running()).isEqualTo(InheritedTests.class);
    RunningTest.started("no.such.Class");
    assertThat(Caller.find().running()).isEqualTo(InheritedTests.class);
    RunningTest.finished();
    assertThat(Caller.find().running()).isEqualTo(InheritedTests.class);
  }
}
