- **Settings are named by their environment variables.** Every setting is a `PROPTASTIC_`
  variable, the same name in every edition: `PROPTASTIC_SEED`, `PROPTASTIC_TRIES`,
  `PROPTASTIC_EVENTS`, `PROPTASTIC_COLOR` and the rest. The Settings page heads each with its
  variable, the docs name them so, and the contract lists them. Java still reads each as a system
  property, the variable in lower case with dots for underscores (`proptastic.tries`), which wins
  over the variable as before; nothing you set stops working.
