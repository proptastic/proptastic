- **fuzz's worker takes the next property's search as soon as the last one ends.** The worker
  said a search's last line before it marked the search done, so a `FUZZ` sent right after that
  line could be answered `ERROR a search is already running`, and `fuzz` with more properties
  than workers could leave one unsearched. It's now marked done first.
