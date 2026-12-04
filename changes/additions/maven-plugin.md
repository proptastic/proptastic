- **A Maven plugin.** `io.proptastic:proptastic-maven-plugin`, goal prefix `proptastic`, runs the
  CLI's five commands from a Maven build with no native CLI: `./mvnw proptastic:run`, `fuzz`,
  `explain`, `example` and `corpus`, each option a `-Dproptastic.<name>` user property, each
  command it prints written as `./mvnw` (with `-pl` in a module) takes it. As a build extension
  (`<extensions>true</extensions>`) it sets the settings in its `<configuration>` on Surefire and
  Failsafe, and puts the phase a goal needs before it, so `proptastic:run` compiles and runs the
  tests it answers of (decision 102).
