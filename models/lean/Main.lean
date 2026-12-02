import Trading
import Lean.Data.Json

/-!
The model of the desk's decision, as a program proptastic starts: it speaks proptastic's model
protocol. Its first line names the model, the cases it tells apart and the theorems `lake build`
checked; then, for each line in, one try's reservation, it says which case that is and whether
the order is approved.
-/

open Lean (Json)

-- snippet: walkthrough-lean-model
/-- The cases the model tells apart, and what each means. -/
def outcomes : List (String × String) :=
  [("fits", "the order fits, with room to spare"),
   ("fills", "the order exactly fills the limit"),
   ("breach", "the order would take what's held past the limit")]

/-- The theorems about `reserve`: a name that isn't a theorem here doesn't
compile. -/
def proved : List Lean.Name :=
  [``reserve_keeps_within, ``reserve_rejects_only_breaches]

/-- One reservation in, the model's case and answer out. -/
def answer (line : String) : Except String Json := do
  let order ← (← Json.parse line).getArrVal? 0
  let position ← order.getObjValAs? Nat "position"
  let reserved ← order.getObjValAs? Nat "reserved"
  let quantity ← order.getObjValAs? Nat "quantity"
  let limit ← order.getObjValAs? Nat "limit"
  let outcome := match reserve position reserved quantity limit with
    | .approved _ =>
      if position + reserved + quantity = limit then "fills" else "fits"
    | .rejected => "breach"
  let approved := outcome != "breach"
  return Json.mkObj [("outcome", outcome), ("answer", approved)]
-- end snippet

/-- The first line: the model's name, its cases and what it proved. -/
def hello : Json :=
  Json.mkObj
    [("model", "Trading.reserve"),
     ("outcomes", Json.arr (outcomes.toArray.map fun (name, about) =>
        Json.mkObj [("name", name), ("about", about)])),
     ("proved", Json.arr (proved.toArray.map fun name => Json.str name.toString))]

/-- Answers line after line until stdin closes: one process for every try. -/
partial def serve (stdin stdout : IO.FS.Stream) : IO Unit := do
  let line ← stdin.getLine
  if line.isEmpty then return
  let reply := match answer line with
    | .ok json => json
    | .error message => Json.mkObj [("error", Json.str message)]
  stdout.putStrLn reply.compress
  stdout.flush
  serve stdin stdout

def main : IO Unit := do
  let stdout ← IO.getStdout
  stdout.putStrLn hello.compress
  stdout.flush
  serve (← IO.getStdin) stdout
