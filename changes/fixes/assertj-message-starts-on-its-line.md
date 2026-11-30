- **An AssertJ failure no longer starts with a blank line.** AssertJ's messages begin with a line
  break, so a property asserting with AssertJ printed an empty first line above the assertion. The
  blank lines before a message are now left out; the message keeps its own layout, such as the
  `expected:` and ` but was:` lines.
