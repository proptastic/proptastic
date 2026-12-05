- **A cancelled Gradle build says what the plugin stopped.** When `proptasticRun` or a round of
  `proptasticFuzz` is cancelled, the plugin says what `proptastic` says when stopped,
  `proptastic: stopped with Ctrl-C, … To run it again:` and the task's own command, or what the
  round searched, and the build fails as Gradle fails a cancelled build (decision 102). It's said
  wherever the build's output still goes after the cancel, an IDE's run or the daemon's log: the
  `gradle` client a terminal runs exits on Ctrl-C without waiting for it.
