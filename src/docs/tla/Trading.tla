----------------------------- MODULE Trading -----------------------------
\* A position of 80, a limit of 100, and two orders of 15 that arrive at once:
\* each is fine alone, both together breach the limit. Design picks how an
\* order is approved and executed; TLC asks each whether any interleaving of
\* the orders breaks Within, and, when a worker can crash mid-order, whether
\* every order is still settled and no capacity is held for ever.
EXTENDS Naturals, Sequences, FiniteSets

CONSTANTS Orders, Quantity, Start, Limit, Design, Crashes, Leases

ASSUME Design \in {"check-then-execute", "lock", "reserve", "single-writer", "optimistic"}
ASSUME Crashes \in BOOLEAN /\ Leases \in BOOLEAN

VARIABLES position, status, lock, reserved, seen, version, queue, last

vars == <<position, status, lock, reserved, seen, version, queue, last>>

\* snippet: trading-init
Init == /\ position = Start
        /\ status = [o \in Orders |-> "new"]
        /\ lock = "free"
        /\ reserved = 0
        /\ seen = [o \in Orders |-> 0]   \* the version an order read
        /\ version = 0
        /\ queue = <<>>
        /\ last = <<"Init">>   \* the step taken last, and for which order

Fits(p) == p + Quantity <= Limit
\* end snippet

\* snippet: trading-check-then-execute
\* ---- check then execute: approve on the position the order sees,
\* execute later
Check(o) == /\ Design = "check-then-execute"
            /\ status[o] = "new"
            /\ status' = [status EXCEPT ![o] = IF Fits(position)
                                               THEN "approved"
                                               ELSE "rejected"]
            /\ UNCHANGED <<position, lock, reserved, seen, version, queue>>
            /\ last' = <<"Check", o>>

Execute(o) == /\ Design \in {"check-then-execute", "reserve"}
              /\ status[o] = "approved"
              /\ position' = position + Quantity
              /\ reserved' = IF Design = "reserve" THEN reserved - Quantity
                                                 ELSE reserved
              /\ status' = [status EXCEPT ![o] = "done"]
              /\ UNCHANGED <<lock, seen, version, queue>>
              /\ last' = <<"Execute", o>>
\* end snippet

\* ---- a lock around check and execute
Acquire(o) == /\ Design = "lock"
              /\ status[o] = "new"
              /\ lock = "free"
              /\ lock' = o
              /\ status' = [status EXCEPT ![o] = "locked"]
              /\ UNCHANGED <<position, reserved, seen, version, queue>>
              /\ last' = <<"Acquire", o>>

LockedExecute(o) == /\ Design = "lock"
                    /\ status[o] = "locked"
                    /\ position' = IF Fits(position) THEN position + Quantity ELSE position
                    /\ status' = [status EXCEPT ![o] = IF Fits(position) THEN "done" ELSE "rejected"]
                    /\ lock' = "free"
                    /\ UNCHANGED <<reserved, seen, version, queue>>
                    /\ last' = <<"LockedExecute", o>>

\* snippet: trading-reserve
\* ---- reserve capacity, then execute: deciding and reserving is one step
Reserve(o) == /\ Design = "reserve"
              /\ status[o] = "new"
              /\ IF Fits(position + reserved)
                 THEN /\ reserved' = reserved + Quantity
                      /\ status' = [status EXCEPT ![o] = "approved"]
                 ELSE /\ status' = [status EXCEPT ![o] = "rejected"]
                      /\ UNCHANGED reserved
              /\ UNCHANGED <<position, lock, seen, version, queue>>
              /\ last' = <<"Reserve", o>>
\* end snippet

\* ---- a single writer takes orders from a queue, one at a time
Submit(o) == /\ Design = "single-writer"
             /\ status[o] = "new"
             /\ queue' = Append(queue, o)
             /\ status' = [status EXCEPT ![o] = "queued"]
             /\ UNCHANGED <<position, lock, reserved, seen, version>>
             /\ last' = <<"Submit", o>>

Write == /\ Design = "single-writer"
         /\ queue # <<>>
         /\ LET o == Head(queue) IN
              /\ position' = IF Fits(position) THEN position + Quantity ELSE position
              /\ status' = [status EXCEPT ![o] = IF Fits(position) THEN "done" ELSE "rejected"]
         /\ queue' = Tail(queue)
         /\ UNCHANGED <<lock, reserved, seen, version>>
         /\ last' = <<"Write", Head(queue)>>

\* ---- optimistic: read a version, commit only if it hasn't moved, else retry
Read(o) == /\ Design = "optimistic"
           /\ status[o] = "new"
           /\ seen' = [seen EXCEPT ![o] = version]
           /\ status' = [status EXCEPT ![o] = IF Fits(position) THEN "approved" ELSE "rejected"]
           /\ UNCHANGED <<position, lock, reserved, version, queue>>
           /\ last' = <<"Read", o>>

Commit(o) == /\ Design = "optimistic"
             /\ status[o] = "approved"
             /\ IF seen[o] = version
                THEN /\ position' = position + Quantity
                     /\ version' = version + 1
                     /\ status' = [status EXCEPT ![o] = "done"]
                ELSE /\ status' = [status EXCEPT ![o] = "new"]   \* moved: read again
                     /\ UNCHANGED <<position, version>>
             /\ UNCHANGED <<lock, reserved, seen, queue>>
             /\ last' = <<"Commit", o>>

\* snippet: trading-crash
\* ---- a fault: an order's worker stops mid-order, holding what it held
Crash(o) == /\ Crashes
            /\ status[o] \in {"approved", "locked"}
            /\ status' = [status EXCEPT ![o] = "crashed"]
            /\ UNCHANGED <<position, lock, reserved, seen, version, queue>>
            /\ last' = <<"Crash", o>>

\* ---- a reservation with a lease: a crashed order's runs out, and its
\* capacity returns
Expire(o) == /\ Design = "reserve" /\ Leases
             /\ status[o] = "crashed"
             /\ reserved' = reserved - Quantity
             /\ status' = [status EXCEPT ![o] = "expired"]
             /\ UNCHANGED <<position, lock, seen, version, queue>>
             /\ last' = <<"Expire", o>>
\* end snippet

Next == \/ \E o \in Orders : \/ Check(o) \/ Execute(o) \/ Acquire(o) \/ LockedExecute(o)
                             \/ Reserve(o) \/ Submit(o) \/ Read(o) \/ Commit(o)
                             \/ Crash(o) \/ Expire(o)
        \/ Write

Spec == Init /\ [][Next]_vars

\* Every step that can be taken is taken in the end: nothing waits for ever.
FairSpec == Spec /\ WF_vars(Next)

\* snippet: trading-properties
\* The limit holds in every state.
Within == position <= Limit

\* Every order is decided in the end: done or rejected.
EventuallyDecided == <>(\A o \in Orders : status[o] \in {"done", "rejected"})

\* Every order is settled in the end, a crashed one included: none waits
\* for ever.
EventuallySettled ==
    <>(\A o \in Orders :
          status[o] \in {"done", "rejected", "crashed", "expired"})

\* What's reserved is what approved orders still hold.
NoLostCapacity ==
    reserved = Quantity * Cardinality({o \in Orders : status[o] = "approved"})

\* In the end, no capacity is held for an order that won't execute.
EventuallyReleased == <>[]NoLostCapacity

\* With leases, what's reserved is an approved order's, or a crashed
\* one's not yet expired.
Accounted ==
    LET holding == {o \in Orders : status[o] \in {"approved", "crashed"}}
    IN  reserved = Quantity * Cardinality(holding)
\* end snippet
=============================================================================
