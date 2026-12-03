- **A sum of bounded items shrinks to the fewest full ones.** A basket of items up to 1,000 cents
  that failed at 5,000 or more shrank to whatever the last deletion left, `[384, 835, 883, 905, 993,
  1000]`, as dropping or lowering any one item alone took the sum below. Shrinking now spreads an
  item over the room the others have and deletes it, so it reaches `[1000, 1000, 1000, 1000, 1000]`
  from every seed.
