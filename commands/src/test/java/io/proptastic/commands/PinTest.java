package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** proptastic-rs's pin tests: where a pin goes, what's refused, and taking it out exactly. */
class PinTest {
  private static final String TEST =
      """
      class CalendarTest {
        @Test
        void novemberHas30Days() {
          forAll(integers().atLeast(1).atMost(3_000))
              .check(year -> assertTrue(Calendar.daysIn(11, year) == 30));
        }
      }
      """;

  @Test
  void aPinGoesAfterTheForAllLineIndentedAsTheChain() throws Exception {
    var pinned = Pin.insert(TEST, 4, ".example(1)", "c890c8808");
    assertThat(pinned.line()).isEqualTo(5);
    assertThat(pinned.inserted()).isEqualTo("        .example(1).via(\"proptastic: c890c8808\")");
    assertThat(pinned.text())
        .isEqualTo(
            TEST.replace(
                "        .check(",
                "        .example(1).via(\"proptastic: c890c8808\")\n        .check("));
  }

  @Test
  void aPinGoesAfterTheChainsLastExample() throws Exception {
    var source =
        """
            forAll(lists(integers()))
              .example(List.of())
              .examples(List.of(1), List.of(2))
              .seed(1)
              .check(xs -> {});
        """;
    var pinned = Pin.insert(source, 1, ".example(List.of(0, 0))", "ca97c5d54");
    assertThat(pinned.line()).isEqualTo(4);
    assertThat(pinned.text().lines().skip(3).findFirst())
        .contains("      .example(List.of(0, 0)).via(\"proptastic: ca97c5d54\")");
  }

  @Test
  void aChainItDoesntEditIsRefused() {
    assertThatThrownBy(() -> Pin.insert(TEST, 3, ".example(1)", "c1"))
        .hasMessage(
            "that line has no forAll(, orderLaws( or equalityLaws( now: the code moved, or the chain"
                + " is built elsewhere");
    assertThatThrownBy(() -> Pin.insert(TEST, 40, ".example(1)", "c1"))
        .hasMessage("the file is shorter than that now");
    assertThatThrownBy(() -> Pin.insert(TEST, 0, ".example(1)", "c1"))
        .hasMessage("the file is shorter than that now");
    assertThatThrownBy(
            () ->
                Pin.insert(
                    "forAll(integers(),\n    strings())\n    .check(x -> {});\n",
                    1,
                    ".example(1)",
                    "c1"))
        .hasMessage("its forAll(…) call spans more than one line");
    assertThatThrownBy(() -> Pin.insert("forAll(integers());\n}\n", 1, ".example(1)", "c1"))
        .hasMessage("its chain doesn't go on to a line of its own after forAll(…)");
    assertThatThrownBy(() -> Pin.insert("forAll(integers())\n", 1, ".example(1)", "c1"))
        .hasMessage("its chain doesn't go on to a line of its own after forAll(…)");
    assertThatThrownBy(
            () ->
                Pin.insert(
                    "forAll(integers())\n  .example(\n    1)\n  .check(x -> {});\n",
                    1,
                    ".example(2)",
                    "c1"))
        .isInstanceOf(Pin.Refused.class)
        .hasMessage("the .example(…) on line 2 spans more than one line");
  }

  @Test
  void aPinGoesInAChainTheLawsStart() throws Exception {
    var order = "    orderLaws(integers(), BY_PRIORITY).check();\n";
    var pinned = Pin.insert(order, 1, ".example(/* a */ 0, /* b */ -7, /* c */ 1)", "c1");
    assertThat(pinned.line()).isEqualTo(2);
    assertThat(pinned.text())
        .isEqualTo(
            """
                orderLaws(integers(), BY_PRIORITY)
                    .example(/* a */ 0, /* b */ -7, /* c */ 1).via("proptastic: c1")
                    .check();
            """);
    assertThat(Pin.remove(pinned.text(), "c1").orElseThrow().text())
        .isEqualTo("    orderLaws(integers(), BY_PRIORITY)\n        .check();\n");
    var equality =
        """
            equalityLaws(any(Order.class))
                .example(/* a */ new Order(1), /* b */ new Order(1), /* c */ new Order(2))
                .tries(50)
                .check();
        """;
    var after = Pin.insert(equality, 1, ".example(/* a */ null)", "c2");
    assertThat(after.line()).isEqualTo(3);
    assertThat(after.inserted())
        .isEqualTo("        .example(/* a */ null).via(\"proptastic: c2\")");
  }

  @Test
  void theFirstCallOnTheLineThatStartsAChainIsTheOneItBreaksAfter() throws Exception {
    var laws = "  equalityLaws(strings().filter(s -> !s.equals(\"forAll(\"))).check();\n";
    assertThat(Pin.insert(laws, 1, ".example(\"\")", "c1").text())
        .startsWith(
            "  equalityLaws(strings().filter(s -> !s.equals(\"forAll(\")))\n      .example(");
    var forAll = "  forAll(strings().filter(s -> !s.equals(\"orderLaws(\"))).check(s -> {});\n";
    assertThat(Pin.insert(forAll, 1, ".example(\"\")", "c1").text())
        .startsWith("  forAll(strings().filter(s -> !s.equals(\"orderLaws(\")))\n      .example(");
  }

  @Test
  void aLawsChainItDoesntEditIsRefusedNamingItsCall() {
    assertThatThrownBy(
            () ->
                Pin.insert(
                    "orderLaws(integers(),\n    ORDER)\n    .check();\n", 1, ".example(1)", "c1"))
        .hasMessage("its orderLaws(…) call spans more than one line");
    assertThatThrownBy(() -> Pin.insert("equalityLaws(integers());\n", 1, ".example(1)", "c1"))
        .hasMessage("its chain doesn't go on to a line of its own after equalityLaws(…)");
  }

  @Test
  void aChainOnOneLineIsBrokenBeforeThePinsPlace() throws Exception {
    var source =
        "    forAll(integers()).tries(5).check(x -> {\n      assertTrue(x > 0);\n    });\n";
    var pinned = Pin.insert(source, 1, ".example(0)", "c1");
    assertThat(pinned.line()).isEqualTo(2);
    assertThat(pinned.text())
        .isEqualTo(
            """
                forAll(integers())
                    .example(0).via("proptastic: c1")
                    .tries(5).check(x -> {
                  assertTrue(x > 0);
                });
            """);
    var after = "    forAll(integers()).example(1).check(x -> {});\n";
    assertThat(Pin.insert(after, 1, ".example(0)", "c1").text())
        .isEqualTo(
            """
                forAll(integers()).example(1)
                    .example(0).via("proptastic: c1")
                    .check(x -> {});
            """);
  }

  @Test
  void aPinPastTheWidthPutsItsViaOnALineOfItsOwn() throws Exception {
    var wide = ".example(\"" + "a".repeat(80) + "\")";
    var pinned = Pin.insert(TEST, 4, wide, "c1");
    assertThat(pinned.text())
        .contains("        " + wide + "\n        .via(\"proptastic: c1\")\n        .check(");
    var found = Pin.find(pinned.text(), "c1").orElseThrow();
    assertThat(found).isEqualTo(new Pin.Found(5, wide + ".via(\"proptastic: c1\")"));
    assertThat(Pin.remove(pinned.text(), "c1").orElseThrow().text()).isEqualTo(TEST);
  }

  @Test
  void aPinIsFoundWhereverTheFormatterMovedIt() throws Exception {
    var joined = "    forAll(integers()).example(1).via(\"proptastic: c1\").check(x -> {});\n";
    assertThat(Pin.remove(joined, "c1").orElseThrow().text())
        .isEqualTo("    forAll(integers()).check(x -> {});\n");
    var split =
        "  forAll(integers())\n      .example(\n          1)\n      .via(\"proptastic: c1\")\n"
            + "      .check(x -> {});";
    var removed = Pin.remove(split, "c1").orElseThrow();
    assertThat(removed.text()).isEqualTo("  forAll(integers())\n      .check(x -> {});");
    assertThat(removed.found()).isEqualTo(new Pin.Found(2, ".example(1).via(\"proptastic: c1\")"));
    assertThat(Pin.find(joined.replace("\")", "\") // mine"), "c1")).isEmpty();
    var last = "  forAll(integers())\r\n      .example(1).via(\"proptastic: c1\")";
    assertThat(Pin.remove(last, "c1").orElseThrow().text()).isEqualTo("  forAll(integers())");
  }

  @Test
  void aStringWithAParenthesisDoesntCloseTheCall() throws Exception {
    var source = "forAll(strings().filter(s -> !s.equals(\")\")))\n  .check(s -> {});\n";
    assertThat(Pin.insert(source, 1, ".example(\"\")", "c1").line()).isEqualTo(2);
    var escaped = "forAll(strings().filter(s -> !s.equals(\"\\\")(\")))\n  .check(s -> {});\n";
    assertThat(Pin.insert(escaped, 1, ".example('a')", "c1").line()).isEqualTo(2);
    var unclosed = "forAll(strings().example(\")\"\n  ).check(s -> {});\n";
    assertThatThrownBy(() -> Pin.insert(unclosed, 1, ".example(1)", "c1"))
        .hasMessage("its forAll(…) call spans more than one line");
  }

  @Test
  void windowsLineEndingsAreKept() throws Exception {
    var source = TEST.replace("\n", "\r\n");
    var pinned = Pin.insert(source, 4, ".example(1)", "c890c8808");
    assertThat(pinned.text()).contains("3_000))\r\n        .example(1)").endsWith("}\r\n");
    assertThat(Pin.remove(pinned.text(), "c890c8808").orElseThrow().text()).isEqualTo(source);
  }

  @Test
  void theLinePinnedIsFoundAndTakenOutExactly() throws Exception {
    var pinned = Pin.insert(TEST, 4, ".example(1)", "c890c8808");
    assertThat(Pin.mentions(pinned.text(), "c890c8808")).isTrue();
    var found = Pin.find(pinned.text(), "c890c8808").orElseThrow();
    assertThat(found.line()).isEqualTo(5);
    var removed = Pin.remove(pinned.text(), "c890c8808").orElseThrow();
    assertThat(removed.text()).isEqualTo(TEST);
    assertThat(removed.found()).isEqualTo(found);
    assertThat(Pin.remove(TEST, "c890c8808")).isEmpty();
    var changed = pinned.text().replace(".example(1)", ".example(1).seed(2)");
    assertThat(Pin.find(changed, "c890c8808")).isEmpty();
    assertThat(Pin.mentions(changed, "c890c8808")).isTrue();
    assertThat(Pin.find("  .example(\"x\".via(\"proptastic: c1\")\n", "c1")).isEmpty();
    var noTrailing = TEST.stripTrailing();
    assertThat(Pin.insert(noTrailing, 4, ".example(1)", "c1").text()).doesNotEndWith("\n");
  }
}
