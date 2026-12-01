---------------------------- MODULE Bank ----------------------------
\* The docs' bank: deposits, withdrawals and transfers between people.
\* A withdrawal or transfer the payer can't afford changes nothing, as the
\* bank refuses it. A transfer leaves the payer at once and is in flight
\* until it settles, and pending transfers may settle in any order.
EXTENDS Naturals, Sequences

CONSTANTS People, Amounts, MaxTotal, MaxPending

VARIABLES balance, pending

vars == <<balance, pending>>

RECURSIVE SumSeq(_)
SumSeq(s) == IF s = <<>> THEN 0 ELSE Head(s)[2] + SumSeq(Tail(s))

RECURSIVE SumOver(_)
SumOver(S) == IF S = {} THEN 0
              ELSE LET p == CHOOSE q \in S : TRUE IN balance[p] + SumOver(S \ {p})

Total == SumOver(People) + SumSeq(pending)

Init == /\ balance = [p \in People |-> 0]
        /\ pending = <<>>

Deposit(p, a) ==
    /\ Total + a <= MaxTotal
    /\ balance' = [balance EXCEPT ![p] = @ + a]
    /\ UNCHANGED pending

Withdraw(p, a) ==
    /\ balance' = IF balance[p] >= a THEN [balance EXCEPT ![p] = @ - a] ELSE balance
    /\ UNCHANGED pending

Transfer(from, to, a) ==
    /\ from # to
    /\ Len(pending) < MaxPending
    /\ IF balance[from] >= a
       THEN /\ balance' = [balance EXCEPT ![from] = @ - a]
            /\ pending' = Append(pending, <<to, a>>)
       ELSE UNCHANGED vars

\* Any pending transfer may settle next: the spec doesn't fix the order.
Settle(i) ==
    /\ i \in 1..Len(pending)
    /\ balance' = [balance EXCEPT ![pending[i][1]] = @ + pending[i][2]]
    /\ pending' = [j \in 1..(Len(pending) - 1) |-> IF j < i THEN pending[j] ELSE pending[j + 1]]

Next ==
    \/ \E p \in People, a \in Amounts : Deposit(p, a)
    \/ \E p \in People, a \in Amounts : Withdraw(p, a)
    \/ \E f, t \in People, a \in Amounts : Transfer(f, t, a)
    \/ \E i \in 1..MaxPending : Settle(i)

Spec == Init /\ [][Next]_vars

NoNegative == \A p \in People : balance[p] >= 0
MoneyConserved == Total <= MaxTotal
=====================================================================
