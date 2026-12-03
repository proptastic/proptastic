- **Events say which run wrote them, and how sure a pass is.** Each event gains `run`, the test
  process's stamp, and `started`, when its property started, so a tool can tell this run's events
  from the last without trusting a file's time. A pass's event gains `howSure`, the numbers its
  `how sure:` line is worked from, and a pass that followed a model or a spec gains `model` and
  `outcomes`, each outcome with its count, so the CLI's `explain` can say all of it from the event
  (decision 61). A follow whose outcome never came up no longer leaves a pass's event behind.
