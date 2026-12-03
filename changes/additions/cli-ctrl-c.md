- **Ctrl-C stops `fuzz` and `run` cleanly.** The contract now says `run` exits 130 when Ctrl-C
  stops it, as `fuzz` does, and `fuzz` stops its search, says what it searched and keeps the
  corpus. `PROPTASTIC_TERM_PROGRESS` says whether `fuzz` shows its progress in the terminal's tab,
  over what the terminal says of itself.
