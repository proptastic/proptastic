package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** proptastic-rs's selection tests: by id, by name, by line, and the line again when wrong. */
class SelectTest {
  private static final Module MODULE =
      new Module(Path.of("/work"), Path.of("/work/build/proptastic"));

  private static Module.Known property(String className, String method, Manifest.At at) {
    return property(className, method, at, null);
  }

  private static Module.Known property(
      String className, String method, Manifest.At at, String displayName) {
    var id = className + "#" + method + "()";
    return new Module.Known(
        MODULE,
        new Manifest.Property(
            id,
            className,
            method,
            id,
            "",
            "0x1",
            "random",
            100,
            "local",
            Optional.ofNullable(at),
            Optional.empty(),
            Optional.ofNullable(displayName)));
  }

  private static List<Module.Known> known() {
    var sort = "com/example/SortTest.java";
    return List.of(
        property("com.example.SortTest", "sortKeepsSize", new Manifest.At(sort, 31)),
        property("com.example.SortTest", "sortIsOrdered", new Manifest.At(sort, 44)),
        property("com.example.BankTest", "sortKeepsSize", null),
        property(
            "com.example.Outer$Inner", "balances", new Manifest.At("com/example/Outer.java", 9)));
  }

  private static Select select(String line) {
    return select(known(), line);
  }

  private static Select select(List<Module.Known> known, String line) {
    var args = line.isEmpty() ? List.<String>of() : Arrays.asList(line.split(" "));
    return new Select(known, args, Spelling.CLI);
  }

  private static List<String> ids(List<Module.Known> chosen) {
    return chosen.stream().map(each -> each.property().id()).toList();
  }

  @Test
  void nothingNamedIsEveryProperty() {
    assertThat(select("").chosen(List.of(), List.of())).hasSize(4);
  }

  @Test
  void aPropertyIsNamedByItsIdItsHeaderOrItsMethodWhenOneHasIt() {
    var select = select("run");
    assertThat(ids(select.chosen(List.of("com.example.SortTest#sortIsOrdered()"), List.of())))
        .containsExactly("com.example.SortTest#sortIsOrdered()");
    assertThat(ids(select.chosen(List.of("SortTest#sortKeepsSize"), List.of())))
        .containsExactly("com.example.SortTest#sortKeepsSize()");
    assertThat(ids(select.chosen(List.of("Inner#balances"), List.of())))
        .containsExactly("com.example.Outer$Inner#balances()");
    assertThat(select.chosen(List.of("sortIsOrdered", "SortTest#sortIsOrdered"), List.of()))
        .hasSize(1);
  }

  /** Two classes {@code WhenDup}, each nested in its own, and a test its framework names. */
  private static List<Module.Known> nested() {
    return List.of(
        property("com.example.NestedTest$Inner$Deeper", "keepsSizeDeep", null),
        property("com.example.CartTest$WhenDup", "keeps", null),
        property("com.example.BasketTest$WhenDup", "keeps", null),
        property("com.example.SortTest", "keepsSizeNamed", null, "sorting keeps every element"));
  }

  @Test
  void aNestedPropertyIsNamedFromItsOutermostClass() {
    var select = select(nested(), "run");
    assertThat(ids(select.chosen(List.of("NestedTest$Inner$Deeper#keepsSizeDeep"), List.of())))
        .containsExactly("com.example.NestedTest$Inner$Deeper#keepsSizeDeep()");
    assertThat(ids(select.chosen(List.of("Deeper#keepsSizeDeep"), List.of())))
        .containsExactly("com.example.NestedTest$Inner$Deeper#keepsSizeDeep()");
    assertThat(ids(select.chosen(List.of("BasketTest$WhenDup#keeps"), List.of())))
        .containsExactly("com.example.BasketTest$WhenDup#keeps()");
    assertThatThrownBy(() -> select.chosen(List.of("WhenDup#keeps"), List.of()))
        .hasMessageStartingWith("WhenDup#keeps is the name of 2 properties:");
    assertThat(Module.header(nested().get(0).property()))
        .isEqualTo("NestedTest$Inner$Deeper#keepsSizeDeep");
  }

  @Test
  void aPropertyIsNamedByTheNameItsFrameworkShows() {
    var select = select(nested(), "run");
    assertThat(ids(select.chosen(List.of("sorting keeps every element"), List.of())))
        .containsExactly("com.example.SortTest#keepsSizeNamed()");
    assertThat(ids(select.chosen(List.of("keepsSizeNamed"), List.of())))
        .containsExactly("com.example.SortTest#keepsSizeNamed()");
    assertThat(Module.shown(nested().get(3).property()))
        .isEqualTo("SortTest#keepsSizeNamed (\"sorting keeps every element\")");
    assertThat(Module.shown(nested().get(0).property()))
        .isEqualTo("NestedTest$Inner$Deeper#keepsSizeDeep");
  }

  @Test
  void aNameTwoPropertiesHaveAsksForAnId() {
    assertThatThrownBy(
            () -> select("run --only=sortKeepsSize").chosen(List.of("sortKeepsSize"), List.of()))
        .hasMessage(
            "sortKeepsSize is the name of 2 properties: com.example.SortTest#sortKeepsSize() and"
                + " com.example.BankTest#sortKeepsSize(). Name one by its id:\n  proptastic run"
                + " --only='com.example.SortTest#sortKeepsSize()'")
        .extracting(failure -> ((Failure) failure).code())
        .isEqualTo(Failure.Code.UNKNOWN_PROPERTY);
    assertThatThrownBy(() -> select("").chosen(List.of("sortKeepsSize"), List.of()))
        .hasMessageEndingWith("Name one by its id.");
  }

  @Test
  void aNameNoPropertyHasOffersTheCloseOneOrListsThem() {
    var select = select("run . --only sortIsOrderd");
    assertThatThrownBy(() -> select.chosen(List.of("sortIsOrderd"), List.of()))
        .hasMessage(
            "there's no property sortIsOrderd. There's one called sortIsOrdered.\n  proptastic run"
                + " . --only sortIsOrdered");
    assertThatThrownBy(() -> select.chosen(List.of("frobnicate"), List.of()))
        .hasMessage(
            "there's no property frobnicate. The properties proptastic knows here:"
                + " com.example.SortTest#sortKeepsSize(), com.example.SortTest#sortIsOrdered(),"
                + " com.example.BankTest#sortKeepsSize() and com.example.Outer$Inner#balances().");
  }

  @Test
  void aPluginWritesTheLineAgainItsOwnWay() {
    var gradle = new Spelling("./gradlew proptastic", Spelling.Style.TASK, "");
    var select = new Select(known(), List.of("run", "--only=sortIsOrderd", "--seed=0x1"), gradle);
    assertThatThrownBy(() -> select.chosen(List.of("sortIsOrderd"), List.of()))
        .hasMessageEndingWith(
            "\n  ./gradlew proptasticRun -Pproptastic.only=sortIsOrdered -Pproptastic.seed=0x1");
  }

  @Test
  void aLineIsTheForAllOnItByAPathEndingInTheManifests() {
    var select = select("");
    assertThat(ids(select.chosen(List.of(), List.of("src/test/java/com/example/SortTest.java:44"))))
        .containsExactly("com.example.SortTest#sortIsOrdered()");
    assertThat(ids(select.chosen(List.of(), List.of("com/example/SortTest.java:31"))))
        .containsExactly("com.example.SortTest#sortKeepsSize()");
    assertThat(
            ids(select.chosen(List.of(), List.of("src\\test\\java\\com\\example\\Outer.java:9"))))
        .containsExactly("com.example.Outer$Inner#balances()");
    assertThat(select.chosen(List.of("sortIsOrdered"), List.of("Outer.java:9"))).hasSize(2);
  }

  @Test
  void aLineWithoutAForAllNamesTheLinesOrFilesWithOne() {
    var typed = "src/test/java/com/example/SortTest.java:40";
    assertThatThrownBy(() -> select("run --at=" + typed).chosen(List.of(), List.of(typed)))
        .hasMessage(
            "no property's forAll is on line 40 of src/test/java/com/example/SortTest.java. There"
                + " are forAll calls on lines 31 and 44:\n  proptastic run"
                + " --at=src/test/java/com/example/SortTest.java:44")
        .extracting(failure -> ((Failure) failure).code())
        .isEqualTo(Failure.Code.NO_PROPERTY_AT);
    var select = select("");
    assertThat(select.chosen(List.of(), List.of("example/Outer.java:9"))).hasSize(1);
    assertThatThrownBy(() -> select.chosen(List.of(), List.of("xample/Outer.java:9")))
        .isInstanceOf(Failure.class);
    assertThatThrownBy(() -> select.chosen(List.of(), List.of("com/example/Outer.java:3")))
        .hasMessage(
            "no property's forAll is on line 3 of com/example/Outer.java. There's one on line 9.");
    assertThatThrownBy(() -> select.chosen(List.of(), List.of("Cart.java:3")))
        .hasMessage(
            "no property's forAll is in Cart.java. The files with one: com/example/Outer.java and"
                + " com/example/SortTest.java.");
    assertThatThrownBy(
            () -> select(List.of(known().get(2)), "").chosen(List.of(), List.of("Cart.java:3")))
        .hasMessageEndingWith("No property here says where its forAll is.");
  }

  @Test
  void beforeAFirstRunANameWaitsForIt() {
    assertThatThrownBy(() ->
            select(List.of(), "run shop --only sortKeepsSize --seed=0x1")
                .chosen(List.of("sortKeepsSize"), List.of()))
        .hasMessage(
            "there's no property sortKeepsSize yet: proptastic learns which tests are properties on"
                + " a first run, which runs every test. To run them all, and register them:\n"
                + "  proptastic run shop --seed=0x1");
  }

  /** What {@code line}, its words a {@code |} apart, chooses among {@code known}. */
  private static List<String> selected(List<Module.Known> known, String line) {
    var args = Arrays.asList(line.split("\\|"));
    var given = new HashMap<String, List<String>>();
    for (var word : args.subList(1, args.size())) {
      var option = word.substring(2).split("=", 2);
      given.computeIfAbsent(option[0], name -> new ArrayList<>()).add(option[1]);
    }
    return ids(new Select(known, args, Spelling.CLI).selected(Options.of(given)));
  }

  @Test
  void aPatternChoosesEveryPropertyItMatches() {
    var nested =
        property("codec.TextTest$WhenLong", "readsRoundTrip", null, "a * survives a round trip");
    var known = List.of(property("codec.HeaderTest", "roundTrip", null), nested, known().get(0));
    var header = "codec.HeaderTest#roundTrip()";
    var text = "codec.TextTest$WhenLong#readsRoundTrip()";
    assertThat(selected(known, "run|--only=codec.*")).containsExactly(header, text);
    assertThat(selected(known, "run|--only=*RoundTrip*")).containsExactly(text);
    assertThat(selected(known, "run|--only=*Trip()")).containsExactly(header, text);
    assertThat(selected(known, "run|--only=TextTest$*")).containsExactly(text);
    assertThat(selected(known, "run|--only=* round trip")).containsExactly(text);
    assertThat(selected(known, "run|--only=round*|--only=*")).startsWith(header).hasSize(3);
  }

  @Test
  void aNameThatIsExactlyOneWinsOverThePatternItWouldBe() {
    var starred = property("codec.StarTest", "stars", null, "a * b");
    var known = List.of(property("codec.StarTest", "sums", null, "a and b"), starred);
    assertThat(selected(known, "run|--only=a * b")).containsExactly("codec.StarTest#stars()");
    assertThat(selected(known, "run|--only=a *")).hasSize(2);
    var twins = List.of(starred, property("codec.OtherTest", "stars", null, "a * b"));
    assertThatThrownBy(() -> selected(twins, "run|--only=a * b"))
        .hasMessageStartingWith("a * b is the name of 2 properties: ");
  }

  @Test
  void aPatternThatMatchesNothingOffersAWiderOneOrThePropertiesThereAre() {
    assertThatThrownBy(() -> selected(known(), "fuzz|--for=30m|--only=Keeps*"))
        .hasMessage(
            "no property matches Keeps*, which has to match a whole name. *Keeps* matches 2:\n"
                + "  proptastic fuzz --for=30m --only='*Keeps*'")
        .extracting(failure -> ((Failure) failure).code())
        .isEqualTo(Failure.Code.UNKNOWN_PROPERTY);
    assertThatThrownBy(() -> selected(known(), "run|--skip=*Parser*"))
        .hasMessage(
            "no property matches *Parser*. The properties proptastic knows here:"
                + " com.example.SortTest#sortKeepsSize(), com.example.SortTest#sortIsOrdered(),"
                + " com.example.BankTest#sortKeepsSize() and com.example.Outer$Inner#balances().");
  }

  @Test
  void skipTakesTheSameFormsAndWinsOverOnlyAndAt() {
    var ordered = "com.example.SortTest#sortIsOrdered()";
    var inner = "com.example.Outer$Inner#balances()";
    assertThat(selected(known(), "run|--skip=balances|--skip=*Keeps*")).containsExactly(ordered);
    assertThat(selected(known(), "run|--only=*sort*|--skip=*Keeps*")).containsExactly(ordered);
    assertThat(selected(known(), "run|--at=SortTest.java:44|--only=balances|--skip=Inner#balances"))
        .containsExactly(ordered);
    assertThat(selected(known(), "run|--only=balances|--skip=*Keeps*")).containsExactly(inner);
    assertThatThrownBy(() -> selected(known(), "run|--skip=sortKeepsSize"))
        .hasMessageEndingWith("\n  proptastic run --skip='com.example.SortTest#sortKeepsSize()'");
  }

  @Test
  void aSkipThatLeavesNothingSaysSoAndTheLineWithoutIt() {
    assertThatThrownBy(() -> selected(known(), "fuzz|--for=30m|--only=*Keeps*|--skip=*sort*"))
        .hasMessage(
            "--skip leaves out every property --only chose, so there's none left:"
                + " com.example.SortTest#sortKeepsSize() and com.example.BankTest#sortKeepsSize()."
                + " Without it:\n  proptastic fuzz --for=30m --only='*Keeps*'");
    assertThatThrownBy(() -> selected(known(), "run|--skip=*"))
        .hasMessageStartingWith("--skip leaves out every property here, ")
        .hasMessageEndingWith(". Without it:\n  proptastic run");
  }

  @Test
  void beforeAFirstRunASkipWaitsForItAndExplainNeverTakesAPattern() {
    assertThatThrownBy(() -> selected(List.of(), "run|--skip=*Slow*|--seed=0x1"))
        .hasMessageStartingWith("there's no property *Slow* yet: ")
        .hasMessageEndingWith("\n  proptastic run --seed=0x1");
    assertThatThrownBy(() -> select("explain").chosen(List.of("*Keeps*"), List.of()))
        .hasMessageStartingWith("there's no property *Keeps*. ");
  }

  @Test
  void aListPastTenSaysHowManyMore() {
    var names = IntStream.rangeClosed(1, 12).mapToObj(number -> "p" + number).toList();
    assertThat(Text.listed(names)).isEqualTo("p1, p2, p3, p4, p5, p6, p7, p8, p9, p10, and 2 more");
    assertThat(Text.listed(List.of("a"))).isEqualTo("a");
  }

  @Test
  void aSwapIsOneEditAndTheNearestLengthWinsATie() {
    assertThat(Similar.edits("tset", "test")).isEqualTo(1);
    assertThat(Similar.edits("tset", "set")).isEqualTo(1);
    assertThat(Similar.edits("kitten", "sitting")).isEqualTo(3);
    assertThat(Similar.closest("tset", List.of("set", "test"))).contains("test");
    assertThat(Similar.closest("lsit", List.of("edit", "list"))).contains("list");
    assertThat(Similar.closest("x", List.of("abc"))).isEmpty();
  }
}
