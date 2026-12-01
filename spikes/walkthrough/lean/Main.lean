import Trading
import Lean.Data.Json

/-! The model as an oracle. Each line in is one reservation,
  {"position":80,"reserved":0,"quantity":15,"limit":100}
and each line out is the model's outcome, {"outcome":"approved","reserved":15} or
{"outcome":"rejected"}, or {"error":"…"} when a line can't be read. -/

open Lean (Json)

/-- One line in, the model's answer out. -/
def answer (line : String) : Except String Json := do
  let input ← Json.parse line
  let position ← input.getObjValAs? Nat "position"
  let reserved ← input.getObjValAs? Nat "reserved"
  let quantity ← input.getObjValAs? Nat "quantity"
  let limit ← input.getObjValAs? Nat "limit"
  return match reserve position reserved quantity limit with
    | .approved after => Json.mkObj [("outcome", "approved"), ("reserved", after)]
    | .rejected => Json.mkObj [("outcome", "rejected")]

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
