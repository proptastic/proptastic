---------------------------- MODULE SingleWriter ----------------------------
\* version: 1
\* A single writer takes orders from a queue, one at a time.
EXTENDS Desk, Sequences

VARIABLE queue

vars == <<position, status, queue>>

Init == DeskInit /\ queue = <<>>

\* snippet: design-single-writer
Submit(o) ==
  /\ status[o] = "new"
  /\ queue' = Append(queue, o)
  /\ status' = [status EXCEPT ![o] = "queued"]
  /\ UNCHANGED position

Write ==
  /\ queue # <<>>
  /\ LET o == Head(queue) IN
       IF Fits(position)
         THEN /\ position' = position + Quantity
              /\ status' = [status EXCEPT ![o] = "done"]
         ELSE /\ status' = [status EXCEPT ![o] = "rejected"]
              /\ UNCHANGED position
  /\ queue' = Tail(queue)

Next == (\E o \in Orders : Submit(o)) \/ Write
\* end snippet

FairSpec == Init /\ [][Next]_vars /\ WF_vars(Next)

==============================================================================
