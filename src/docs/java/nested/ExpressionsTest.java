package nested;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/recursive.mdx: a printer that drops the brackets a subtraction needs. */
class ExpressionsTest {
  // snippet: nested-expressions
  sealed interface Expr {}

  record Num(int value) implements Expr {}

  record Minus(Expr left, Expr right) implements Expr {}

  // end snippet

  // snippet: nested-print
  static String print(Expr expr) {
    return expr instanceof Minus minus
        ? print(minus.left()) + " - " + print(minus.right())
        : "" + ((Num) expr).value();
  }

  // end snippet

  /** Reads what {@link #print} writes, from the left, as every calculator does. */
  static Expr parse(String text) {
    int last = text.lastIndexOf(" - ");
    return last < 0
        ? new Num(Integer.parseInt(text))
        : new Minus(parse(text.substring(0, last)), parse(text.substring(last + 3)));
  }

  // snippet: nested-drawn
  static final Domain<Expr> NUMBERS = integers().atLeast(0).atMost(99).map(Num::new);

  static final Domain<Expr> EXPRESSIONS =
      recursive(NUMBERS, inner -> domain(inner, inner, Minus::new));

  // end snippet

  @Tag("failing")
  // snippet: nested-reads-back
  @Test
  void whatIsPrintedReadsBack() {
    forAll(EXPRESSIONS).check(expr -> assertEquals(expr, parse(print(expr))));
  }
  // end snippet
}
