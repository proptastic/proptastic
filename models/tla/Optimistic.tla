----------------------------- MODULE Optimistic -----------------------------
\* version: 1
\* Optimistic retries: check against the version read, commit only if it
\* hasn't moved since, and read again if it has.
EXTENDS Desk

VARIABLES version, seen

vars == <<position, status, version, seen>>

Init == DeskInit /\ version = 0 /\ seen = [o \in Orders |-> 0]

\* snippet: design-optimistic
Read(o) ==
  /\ status[o] \in {"new", "retrying"}
  /\ seen' = [seen EXCEPT ![o] = version]
  /\ status' = [status EXCEPT ![o] =
                  IF Fits(position) THEN "approved" ELSE "rejected"]
  /\ UNCHANGED <<position, version>>

Commit(o) ==
  /\ status[o] = "approved"
  /\ IF seen[o] = version
       THEN /\ position' = position + Quantity
            /\ version' = version + 1
            /\ status' = [status EXCEPT ![o] = "done"]
       ELSE /\ status' = [status EXCEPT ![o] = "retrying"]
            /\ UNCHANGED <<position, version>>
  /\ UNCHANGED seen

Crash(o) ==
  /\ Crashes
  /\ status[o] = "approved"
  /\ status' = [status EXCEPT ![o] = "crashed"]
  /\ UNCHANGED <<position, version, seen>>

Next == \E o \in Orders : Read(o) \/ Commit(o) \/ Crash(o)
\* end snippet

FairSpec == Init /\ [][Next]_vars /\ WF_vars(Next)

\* No order has had to read again: a run that breaks it shows a retry.
NoRetry == \A o \in Orders : status[o] # "retrying"

==============================================================================
