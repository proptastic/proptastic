- **A rerun line in the CLI's words: `PROPTASTIC_COMMANDS=proptastic`.** The proptastic CLI sets
  it on every build it starts, and a failure's `rerun:` line is then
  `proptastic run --only='com.example.SortTest#sortKeepsSize()' --seed=0x…`, the property's id as
  `properties.json` has it, which reruns that property on any build as typed. Without it, or with
  any other value, the line is the build's own, as before (decision 62).
