--------------------------------- MODULE Lock ---------------------------------
\* version: 1
\* A lock around check and execute: one order at a time.
EXTENDS Desk

VARIABLE lock

vars == <<position, status, lock>>

Init == DeskInit /\ lock = "free"

\* snippet: design-lock
Acquire(o) ==
  /\ status[o] = "new"
  /\ lock = "free"
  /\ lock' = o
  /\ status' = [status EXCEPT ![o] = "locked"]
  /\ UNCHANGED position

Decide(o) ==
  /\ status[o] = "locked"
  /\ IF Fits(position)
       THEN /\ position' = position + Quantity
            /\ status' = [status EXCEPT ![o] = "done"]
       ELSE /\ status' = [status EXCEPT ![o] = "rejected"]
            /\ UNCHANGED position
  /\ lock' = "free"

Crash(o) ==
  /\ Crashes
  /\ status[o] = "locked"
  /\ status' = [status EXCEPT ![o] = "crashed"]
  /\ UNCHANGED <<position, lock>>

Next == \E o \in Orders : Acquire(o) \/ Decide(o) \/ Crash(o)
\* end snippet

FairSpec == Init /\ [][Next]_vars /\ WF_vars(Next)

==============================================================================
