- **`how sure:` counts only the tries drawn at random.** A pass that followed a model or a spec, or
  ran on threads, also counted the tries `target` had steered and every value `.exhaustively()`
  ran, so its line claimed more than the tries showed. It now says what its event does.
