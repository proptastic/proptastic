- **Health checks: a run says when its domains draw what the check can't use.** Over its first 100
  random tries, a run fails if more than 3 in 4 tries are discarded or filters reject more than 3
  in 4 of the values they draw (`filter`), or if more than 1 in 4 draws take over 10,000 choices
  (`large`), with what to do; drawing that takes over a second only warns (`slow`).
  `.tolerate("filter", "why")` says a check is fine for a property, and it isn't made (decision 46).
