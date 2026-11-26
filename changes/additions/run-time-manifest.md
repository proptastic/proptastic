- **A run lists the properties it found.** Each `check` records its property as it starts in
  `build/proptastic/properties.json` (`target/proptastic` under Maven), one JSON line each: its id,
  class, method, signature, corpus key, domains, seed and where the seed came from, tries, time
  budget and profile. No build tool can tell a property from a plain test, so this is how mutastic
  and other tools find them. Test JVMs running at once take turns writing it, and a mutant's run
  (`proptastic.events=false`) writes none.
