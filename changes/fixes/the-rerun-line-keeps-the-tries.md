- **The rerun line keeps the tries.** A failure found at try 6,865 of `PROPTASTIC_TRIES=20000`
  printed a `rerun:` line with its seed alone, which runs 100 tries and never reaches it. The line
  now keeps the tries, the profile and `require`'s certainty and incomplete settings when the run's
  environment set them: `PROPTASTIC_SEED=0x… PROPTASTIC_TRIES=20000 ./gradlew test --tests '…'`,
  or `--tries=20000` on the `proptastic run` line.
