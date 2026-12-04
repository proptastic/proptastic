- **A domain can say how to write its values as source.** A counterexample holding a type
  proptastic can't write, such as Joda's `Money` or a class of your own, pinned only by seed:
  `pin it: .seed(0x5eed)  // no source form for this input`. `.writtenAs(…)` on its domain says
  how, `money().writtenAs(amount -> "Money.parse(\"" + amount + "\")")`, so the pin line reads
  `.example(Money.parse("USD 0.01"))`, also inside a record or a list. It draws exactly as the
  domain does, so no seed or corpus entry changes (decision 95).
