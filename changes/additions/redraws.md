- **How many draws tell which values mattered is a setting.** After a failure shrinks, each value is
  drawn afresh 20 times to see whether the failure depends on it; `PROPTASTIC_REDRAWS` changes how
  many, and `0` turns the check off, so no `fails for any:` line is printed.
