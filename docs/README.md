# proptastic

A test you write by hand checks the inputs you thought of. Bugs live in the ones you didn't.

Say a bank charges one percent on every transfer. This test sends 100 cents, and it passes:

<!-- snippet: an-example-test -->
```java
@Test
void aTransferOf100KeepsTheTotal() {
  var bank = new BankWithAFee();
  bank.open("alice", 1000);
  bank.open("bob", 0);

  bank.transfer("alice", "bob", 100);

  assertEquals(1000, bank.total());
}
```

The bank has a bug. It charges the fee rounded down, but keeps it rounded to the nearest cent. At
100 cents the two agree, so the test can't see it. At 50 cents, alice pays no fee and the bank
keeps one cent anyway: a cent appears from nowhere. Nobody thought to test 50.

proptastic finds inputs like that for you.

## What a property is

A property is a rule that should hold for every input, not just one. You say which inputs and what
must be true. proptastic tries many inputs, and when one breaks the rule, it shrinks it to the
smallest input that still breaks it. That input is the counterexample.

<!-- snippet: sort-keeps-size -->
```java
@Test
void sortKeepsSize() {
  forAll(lists(integers()))
      .example(List.of(0, 0))
      .check(xs -> assertEquals(xs.size(), sort(xs).size()));
}
```

`forAll(lists(integers()))` says which inputs: lists of integers. `.check(…)` is the rule: sorting
a list keeps its size. `.example(List.of(0, 0))` pins one input, which runs first, every time. It
all runs inside a plain JUnit `@Test`.

## Next

[A bank account](a-bank-account.md) builds one property up in steps, from a single transfer to a
rule checked after every operation. On the way it catches the fee bug, and shows what proptastic
prints when it does.
