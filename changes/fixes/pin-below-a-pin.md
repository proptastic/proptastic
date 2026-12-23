- **`proptasticExample` and `proptastic:example` pin two counterexamples in one file without a run
  between.** A pin moves every property below it down a line, and the next was looked for on the
  line its last run recorded, so it was refused with "that line has no forAll( now". The lines
  proptastic's own pins added are now allowed for, for a proposal too. Code moved by hand is still
  refused.
