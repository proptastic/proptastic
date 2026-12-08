- **`example` pins into a chain the laws start.** `orderLaws(…)` and `equalityLaws(…)` print a pin
  line, and `explain` offers `example` for their failures, but `example` looked only for `forAll(`
  and refused every laws chain: `that line has no forAll( now`. It now pins after any call that
  starts a property, `forAll(…)`, `orderLaws(…)` or `equalityLaws(…)`, breaking a chain kept on one
  line, `orderLaws(integers(), BY_PRIORITY).check();`, as it breaks a `forAll` chain. A test class
  changed since the last run whose only properties are laws is now run whole, so they register.
