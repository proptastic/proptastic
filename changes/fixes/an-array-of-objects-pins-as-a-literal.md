- **An array of objects gets a pin line.** A counterexample holding a `String[]`, such as a record
  with `new String[] {null, null}` in it, printed `pin it: .seed(0x…)`, as only primitive arrays
  had a source form. It now prints `.example(new Names(new String[] {null, null}))`, for any array
  whose elements have a source form, nulls and nested arrays included.
