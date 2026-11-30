import Bank
import Lean.Data.Json

/-! The model as an oracle. Each line in is one transfer,
  {"balances":{"alice":50,"bob":0},"from":"alice","to":"bob","amount":50}
and each line out is the balances after it, {"alice":0,"bob":50},
or {"error":"…"} when a line can't be read. -/

open Lean (Json toJson)

/-- The balances in a JSON object, as the model's list. -/
def balancesOf (json : Json) : Except String Balances := do
  let accounts ← json.getObj?
  let pairs := accounts.foldl (init := []) fun pairs name cents => pairs ++ [(name, cents)]
  pairs.mapM fun (name, cents) => return (name, ← cents.getInt?)

/-- One line in, the model's answer out. -/
def answer (line : String) : Except String Json := do
  let input ← Json.parse line
  let bs ← balancesOf (← input.getObjVal? "balances")
  let payer ← input.getObjValAs? String "from"
  let payee ← input.getObjValAs? String "to"
  let amount ← input.getObjValAs? Int "amount"
  let after := transfer bs payer payee amount
  return Json.mkObj (after.map fun (name, cents) => (name, toJson cents))

/-- Answers line after line, until stdin closes: one process for every try. -/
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
  serve (← IO.getStdin) (← IO.getStdout)
