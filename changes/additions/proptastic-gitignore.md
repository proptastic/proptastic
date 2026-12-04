- **`.proptastic/` ignores a search's inputs for you.** The first time proptastic makes the
  `.proptastic/` folder, it writes a `.gitignore` there listing `fuzz/`, so the inputs a search
  keeps aren't committed by accident, while the corpus and `proposals.yaml` stay where git sees
  them. A `.gitignore` already there is never touched (decision 97).
