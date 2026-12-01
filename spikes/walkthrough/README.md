# Spike walkthrough: from design to tests, TLA+ and Lean together

Not for merging. A spike of the guide Brian asked for: one worked example, one tool per question,
from the design to the tests. The domain is the vault note "TLA Plus vs Lean": a trading desk with
a position of 80 and a limit of 100. Two orders of 15 arrive at once. Each is fine alone, but both
together breach the limit. Everything below was printed by the code here. It runs on proptastic's
`spike/tla` (`.follows`); `.follows` and `agreesWith` become real features after this.

| Question | Tool | Here |
|---|---|---|
| Can any order of events break the design? | TLA+ (TLC) | `tla/` |
| Is the calculation right for every input? | Lean | `lean/` |
| Does the code do what the spec and the model say? | proptastic | `java/src/test` |
| Would the tests notice if the code were wrong? | mutastic | `java/`, run on it |

## 1. Design: TLA+

`tla/Trading.tla` models every architecture the note lists, one `Design` constant each.
`tla/check.sh` runs TLC on each (TLC 2.19, tla2tools v1.7.4):

| Design | `position <= Limit` | Every order decided | A worker crashes mid-order |
|---|---|---|---|
| check then execute | **broken**: 80 → 95 → 110 | yes | — |
| a lock | holds | yes | **stranded**: `EventuallySettled` violated |
| reserve capacity first | holds | yes | **capacity leaks**: `NoLostCapacity` violated |
| reserve, with leases | holds | yes | `Accounted`, `EventuallySettled`, `EventuallyReleased` hold |
| a single writer | holds | yes | not modelled: one writer is the throughput, and its crash stops all |
| optimistic retries | holds | yes | harmless; retries cost under contention |

TLC's trace for check then execute is the note's story:
1. A is approved at 80.
2. B is approved at 80.
3. A executes: 95.
4. B executes: 110.

What separates the four safe designs is the fault, not safety, and that settles the choice:
**reserve with leases**. The spec keeps a history variable, `last = <<"Reserve", B>>`, which says
which step each edge is and for what; step 3 needs it.

## 2. Algorithms: Lean

`lean/Trading.lean`, core Lean 4.36.0, no Mathlib, `lake build`. It proves:
- `execution_is_safe`: an approved order keeps what's held within the limit (the note's).
- `reserve_keeps_within`: an approved reservation keeps position plus reservations within the
  limit, which is the invariant TLA+ needed the decision to keep.
- `reserve_rejects_only_breaches`: the desk refuses only what would breach.
- `incremental_is_full`: a position kept incrementally equals a full recalculation.
- `order_independent`: the position doesn't depend on the order of trades, through
  `sum_of_perm`, which core Lean lacks.

`Main.lean` runs `reserve` as an oracle: one JSON line in, one out.

## 3. Implementation: proptastic

`java/src/main/java/desk/ReservationDesk.java` is the chosen design. Two properties tie it to the
spec and the model:
- **`DeskFollowsTheSpecTest`**:
  - **What it checks:** the desk's steps (`reserve`, `execute`, `crash`, `expire` on orders A, B
    and C) `.follows` the spec's state graph, step by step. It passes 1,000 runs: 4 of 4 actions,
    129 edges reached, 1,475 steps checked, and 0 that left the model.
  - **The race it catches.** A desk that checks without its reservations is the race, shrunk to
    two steps:
    ```
    step 2 is not one spec Trading allows: reserve("B")
      spec allows → … /\ reserved = 15 /\ status = (A :> "approved" @@ B :> "rejected" @@ C :> "new") …
      code did    → … /\ reserved = 30 /\ status = (A :> "approved" @@ B :> "approved" @@ C :> "new") …

    aCheckThenExecuteRaceIsCaught failed after 8 tries (seed 0x5eed)
      shrunk steps:
        1. reserve("A")
        2. reserve("B")    ← position 80, reserved 30, {A=APPROVED, B=APPROVED}
      pin it:
        .example(step("reserve", "A"), step("reserve", "B"))
    ```
- **`ReserveAgreesWithLeanTest`**:
  - **What it checks:** the desk's decision agrees with Lean's `reserve` on 1,000 tries: approved
    640, rejected 360, the edge 148. The Lean round trip is about 115 µs a try.
  - **The off-by-one it catches,** shrunk to the edge:
    ```
    anOffByOneLimitIsCaught failed after 10 tries (seed 0x5eed)
      shrunk counterexample:
        position = 0, reserved = 0, quantity = 1, slack = 0
    ```

## 4. The tests: mutastic

mutastic on `java/`: **26 of 26 caught, 100%**. Getting there taught the walkthrough's lessons:
- **A step that silently does nothing passes a spec check.** Every TLA+ spec allows a stuttering
  step, so a desk whose `execute`, `crash` or `expire` did nothing went unseen: 5 mutants missed.
  - **The fix:** a history variable. The spec records which step each edge is and for what, so a
    step that changes nothing is allowed only where the spec's step for those arguments isn't
    enabled. 5,573 steps did nothing where the spec allowed nothing.
- **An edge the draws never reach is a bug the test never sees.** Drawn apart, four numbers almost
  never make an order exactly fill the limit, so the off-by-one passed 1,000 tries.
  - **The fix:** draw the limit beside what's held (`held + quantity + slack`), and floor the
    edge. The floor turned "agreed 1,000 times" into "agreed, and tried the edge 148 times".
- **"Left the model" is judged by the spec's constants, never by its graph.** Judging by the
  graph hides exactly the states a bug reaches.
- **Planted bugs belong in the tests.** Bug kinds inside `ReservationDesk` gave 3 mutants that
  only the bug's own test ran. As test subclasses (`RaceDesk`, `OffByOneDesk`), they're gone.

## The note's caveat, kept

Neither the spec nor the model makes the code conform. The properties are what tie them: they
check the code against the spec and the model on the inputs they draw, and mutastic says whether
they'd notice a wrong desk. Spectastic, which writes the requirements down, is the stage before
TLA+, and isn't built.

## Run it

```sh
TLA2TOOLS=…/tla2tools.jar tla/check.sh    # the verdicts above, and tla/trading.dot
(cd lean && lake build)                   # the proofs, and the oracle
../../gradlew -p ../.. jar                # proptastic, with .follows
(cd java && ./gradlew test)               # the properties
(cd java && mutastic run .)               # the mutants
```
