- **Health checks judge a run of fewer than 100 tries.** A property with `.tries(50)` whose filter
  threw most values away passed without a word, as the checks waited for 100 random draws. They're
  now judged when the tries end too, on 20 draws or more (decision 46).
