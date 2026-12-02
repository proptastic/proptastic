/-!
# The trading desk's calculation

TLC chose a design, reserve capacity first with leases, and showed it keeps the limit as long as
one decision is right: whether an order fits beside what the position and the reservations
already hold. These theorems say that decision is right for every number, not just the ones TLC
tried.
-/

-- snippet: walkthrough-lean-fits
/-- An order of `quantity` fits when what's held, plus it, stays within
`limit`. -/
def canExecute (held quantity limit : Nat) : Bool :=
  held + quantity ≤ limit

/-- An order that fits keeps what's held within the limit. -/
theorem execution_is_safe (held quantity limit : Nat)
    (fits : canExecute held quantity limit = true) :
    held + quantity ≤ limit := by
  simpa [canExecute] using fits
-- end snippet

-- snippet: walkthrough-lean-reserve
/-- What a reservation does: approved, with what's reserved after it, or
rejected. -/
inductive Outcome where
  | approved (reserved : Nat)
  | rejected
  deriving Repr, DecidableEq

/-- The desk's decision for one order: it fits beside the position and
every reservation. -/
def reserve (position reserved quantity limit : Nat) : Outcome :=
  if canExecute (position + reserved) quantity limit then
    .approved (reserved + quantity)
  else .rejected

/-- An approved order keeps the position and the reservations within the
limit. -/
theorem reserve_keeps_within (position reserved quantity limit after : Nat)
    (approved : reserve position reserved quantity limit = .approved after) :
    position + after ≤ limit := by
  unfold reserve canExecute at approved
  split at approved
  · cases approved
    simp_all
    omega
  · cases approved

/-- A rejected order is one that wouldn't fit: the desk refuses only what
would breach. -/
theorem reserve_rejects_only_breaches (position reserved quantity limit : Nat)
    (rejected : reserve position reserved quantity limit = .rejected) :
    limit < position + reserved + quantity := by
  unfold reserve canExecute at rejected
  split at rejected
  · cases rejected
  · simp_all
-- end snippet

-- snippet: walkthrough-lean-position
/-- The position after `trades`, recalculated in full: the start plus
their sum. -/
def fullPosition (start : Nat) (trades : List Nat) : Nat :=
  start + trades.sum

/-- The position after `trades`, kept as the desk keeps it: each trade
added as it comes. -/
def incrementalPosition (start : Nat) (trades : List Nat) : Nat :=
  trades.foldl (· + ·) start

/-- Keeping the position as trades come gives what a full recalculation
gives. -/
theorem incremental_is_full (start : Nat) (trades : List Nat) :
    incrementalPosition start trades = fullPosition start trades := by
  induction trades generalizing start with
  | nil => simp [incrementalPosition, fullPosition]
  | cons trade rest ih =>
    simp only [incrementalPosition, List.foldl_cons] at *
    rw [ih]
    simp [fullPosition, List.sum_cons]
    omega

/-- Trades in another order have the same sum. Core Lean has no lemma for
it, so it's here. -/
theorem sum_of_perm {trades other : List Nat} (same : trades.Perm other) :
    trades.sum = other.sum := by
  induction same with
  | nil => rfl
  | cons trade _ ih => simp [List.sum_cons, ih]
  | swap first second rest => simp [List.sum_cons]; omega
  | trans _ _ before after => exact before.trans after

/-- The position doesn't depend on the order trades arrive in. -/
theorem order_independent (start : Nat) {trades other : List Nat}
    (same : trades.Perm other) :
    fullPosition start trades = fullPosition start other := by
  simp [fullPosition, sum_of_perm same]
-- end snippet
