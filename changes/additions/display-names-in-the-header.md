- **A failure shows the name a test is shown by.** A test with JUnit's `@DisplayName`, or a TestNG
  `@Test` with a `description`, has it after its own name in the header, quoted and escaped:
  `keepsSizeNamed ("sorting keeps every element") failed after 3 tries (seed 0x5eed)`. `explain`
  and the reports show it too, and `--only` and `explain` take it as a property's name. The
  manifest and the events carry it as `displayName`, a field added within v1. What a seed draws,
  the property's id and its saved files are unchanged (decision 180).
