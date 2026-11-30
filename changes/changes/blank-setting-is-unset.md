- **A blank system property counts as not set, for every setting.** It already did for the seed,
  the profile and the log. Now a blank `-Dproptastic.statistics=` or `-Dproptastic.agent=` leaves
  the choice to the environment variable instead of turning it off, and a blank
  `-Dproptastic.dir=` means the default directory instead of the current one.
