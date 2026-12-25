- **A value's own `toString` can't hide anything in a report.** A line feed or an invisible
  character in it, such as U+202E, which reorders the text after it, was printed as it is. It's now
  escaped, as a string's text already was.
