- **A failure's rerun line can name a build plugin's task.** `PROPTASTIC_COMMANDS` takes a build
  plugin's command and its option prefix as well as `proptastic`, so under the Gradle plugin a
  failure reruns as `./gradlew proptasticRun -Pproptastic.only='…' -Pproptastic.seed=0x…`, and
  under the Maven plugin as `./mvnw proptastic:run -Dproptastic.only='…' -Dproptastic.seed=0x…`
  (decision 102).
