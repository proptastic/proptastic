- **The tests of what a Gradle worker prints pass in any runner.** Three tests read the task name
  and rerun line Gradle's test worker gives, and failed where another runner ran them, such as
  mutastic's worker. They now run their code in a Gradle worker of their own (`GradleWorker`), so
  they check the same thing wherever they run.
