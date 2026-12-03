- **The contract has `run`'s own error cases.** Three more `errorCases`, for what `run` catches once
  it reaches a Gradle build: a property's name the manifest doesn't have (`unknown-property`), a
  line with no `forAll` on it (`no-property-at`), and a build that fails before any property runs
  (`host-failed`, exit 3). `errorPlaces` says what `{registered}` and `{failing}` stand for.
  proptastic-rs runs each case and holds `run` to it.
