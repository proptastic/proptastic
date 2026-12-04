- **The contract says the date, time, decimal and UUID words before their code.** `dates()`,
  `times()`, `dateTimes()`, `instants()`, `durations()`, `offsets()`, `.excluding`, `.on`, `.every`,
  `.inZones`, `decimals()`, `.places` and `uuids()` are in `contract/v1.json` as `planned`
  (decision 78), with their rules (decisions 79 to 82), the anchor, window and edge classes in its
  `calendar`, and each edition's types as E24. `ContractTest` refuses a planned word the Java
  edition already has, and checks the calendar's facts.
