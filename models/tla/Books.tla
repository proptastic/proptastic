-------------------------------- MODULE Books --------------------------------
\* version: 1
\* Two books, each behind its own lock, and two workers moving shares between
\* them in opposite directions: the inherited desk's move, one lock at a time.
EXTENDS Naturals

CONSTANTS Quantity, Start, Limit, Ordered

ASSUME Ordered \in BOOLEAN

VARIABLES position, holder, status

vars == <<position, holder, status>>

\* snippet: books-setup
Books == {"London", "NewYork"}
Workers == {"w1", "w2"}

\* w1 moves London to New York; w2 moves New York to London.
From == [w1 |-> "London", w2 |-> "NewYork"]
To == [w1 |-> "NewYork", w2 |-> "London"]

\* The order the fix locks books in: by name, as the Java compares them.
Rank == [London |-> 1, NewYork |-> 2]

\* The book a worker locks first, and second.
First(w) == IF Ordered /\ Rank[To[w]] < Rank[From[w]] THEN To[w] ELSE From[w]
Second(w) == IF First(w) = From[w] THEN To[w] ELSE From[w]
\* end snippet

Init == /\ position = [b \in Books |-> Start]
        /\ holder = [b \in Books |-> "nobody"]
        /\ status = [w \in Workers |-> "new"]

\* snippet: books-steps
LockFirst(w) ==
  /\ status[w] = "new"
  /\ holder[First(w)] = "nobody"
  /\ holder' = [holder EXCEPT ![First(w)] = w]
  /\ status' = [status EXCEPT ![w] = "has one"]
  /\ UNCHANGED position

LockSecond(w) ==
  /\ status[w] = "has one"
  /\ holder[Second(w)] = "nobody"
  /\ holder' = [holder EXCEPT ![Second(w)] = w]
  /\ status' = [status EXCEPT ![w] = "has both"]
  /\ UNCHANGED position

Move(w) ==
  /\ status[w] = "has both"
  /\ IF position[To[w]] + Quantity <= Limit
       THEN position' = [position EXCEPT ![From[w]] = @ - Quantity,
                                         ![To[w]] = @ + Quantity]
       ELSE UNCHANGED position
  /\ holder' = [b \in Books |-> IF holder[b] = w THEN "nobody" ELSE holder[b]]
  /\ status' = [status EXCEPT ![w] = "done"]

\* Both moves are over: the desk is idle, which isn't a deadlock.
Finished ==
  /\ \A w \in Workers : status[w] = "done"
  /\ UNCHANGED vars

Next == (\E w \in Workers : LockFirst(w) \/ LockSecond(w) \/ Move(w))
        \/ Finished
\* end snippet

Spec == Init /\ [][Next]_vars

\* No book passes its limit.
Within == \A b \in Books : position[b] <= Limit

==============================================================================
