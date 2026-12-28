- **Two tests that follow TLA+ specs at once no longer break each other.** TLC copies its standard
  modules into the temporary folder under their own names, so two runs at the same time could read a
  module cut short, and say the spec didn't parse. Each run now has a temporary folder of its own,
  as in the other editions.
