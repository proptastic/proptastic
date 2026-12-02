- **Colour where it's rendered.** On the test's own terminal, in IntelliJ IDEA's JUnit runner, and
  anywhere `FORCE_COLOR` is set, a failure and a follow's pass are in mutastic's colours: red only
  on the word that says something failed, the input bold, what to copy in cyan. `NO_COLOR` and
  `TERM=dumb` turn it off, and an agent or mutastic always reads plain text. Gradle and Maven stay
  plain unless `PROPTASTIC_COLOR=always`, since they write the same text into their reports.
  Stripped of colour, the text is what it was.
