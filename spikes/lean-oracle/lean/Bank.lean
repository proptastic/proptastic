/-! The bank from the docs' bank-account page: accounts by name, in cents.
A transfer moves money only when the payer has it. -/

/-- Each account's name and balance, in cents. -/
abbrev Balances := List (String × Int)

/-- What `name` has: 0 if it has no account. -/
def balance : Balances → String → Int
  | [], _ => 0
  | (n, cents) :: rest, name => if n = name then cents else balance rest name

/-- Adds `amount` to `name`'s account, opening it at the end if it has none. -/
def credit : Balances → String → Int → Balances
  | [], name, amount => [(name, amount)]
  | (n, cents) :: rest, name, amount =>
    if n = name then (n, cents + amount) :: rest else (n, cents) :: credit rest name amount

/-- All the money in the bank. -/
def total : Balances → Int
  | [] => 0
  | (_, cents) :: rest => cents + total rest

/-- Moves `amount` from `payer` to `payee`, only when the payer has it. -/
def transfer (bs : Balances) (payer payee : String) (amount : Int) : Balances :=
  if balance bs payer ≥ amount then credit (credit bs payer (-amount)) payee amount else bs

/-- Crediting an account adds exactly `amount` to the total. -/
theorem total_credit (bs : Balances) (name : String) (amount : Int) :
    total (credit bs name amount) = total bs + amount := by
  induction bs with
  | nil => simp [credit, total]
  | cons account rest ih =>
    obtain ⟨n, cents⟩ := account
    by_cases h : n = name
    · simp [credit, total, h]
      omega
    · simp [credit, total, h, ih]
      omega

/-- A transfer never changes the total of all balances. -/
theorem transfer_keeps_total (bs : Balances) (payer payee : String) (amount : Int) :
    total (transfer bs payer payee amount) = total bs := by
  unfold transfer
  split
  · rw [total_credit, total_credit]
    omega
  · rfl
