- **The contract has proptastic's own report.** `run` and `fuzz` take `--report=json`, `html` or
  `sarif` (by default json and html), into `report/` in proptastic's directory, apart from the
  build's test report (decision 76). Its JSON is `proptastic.report/v1`: the run, and each
  property's verdict, event, saved counterexample and corpus, with what changed since the last
  report.
