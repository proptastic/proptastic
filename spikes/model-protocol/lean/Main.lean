import Trading
import Wire.Bytes
import Wire.Cbor
import Wire.Proto
import Wire.Sbe
import Lean.Data.Json

/-!
The trading desk's model, speaking each protocol the spike compares. Its first line is always the
JSON handshake, naming the protocol the rest speaks; then one answer per request, as JSON lines
or as frames (four bytes of length, then the body) of CBOR, Protobuf or SBE.

`model-bench <order|trades> <json|cbor|proto|sbe>` serves; with `bench <calls>` after it, it reads
every request on stdin first, then times decoding, answering and encoding them in a loop, with no
pipe: the model's side of a call. `work` in place of the format times the model's work alone.
-/

open Lean (Json toJson)
open Wire

/-- What's asked: one order, or a start and a run of trades. -/
inductive Payload where
  | order
  | trades
  deriving BEq

/-- The protocol after the handshake. -/
inductive Format where
  | json
  | cbor
  | proto
  | sbe
  | work
  deriving BEq

/-- The model's answer to one try: its outcome, by its place in the list, and the answer. -/
structure Answer where
  outcome : Nat
  value : Nat

/-- The cases the model tells apart, and what each means. -/
def outcomes : Payload → List (String × String)
  | .order =>
    [("fits", "the order fits, with room to spare"),
     ("fills", "the order exactly fills the limit"),
     ("breach", "the order would take what's held past the limit")]
  | .trades =>
    [("flat", "no trades: the position is where it started"),
     ("moved", "the position after every trade, added as it comes")]

/-- The desk's decision for one order. -/
def decideOrder (position reserved quantity limit : Nat) : Answer :=
  match reserve position reserved quantity limit with
  | .approved _ => if position + reserved + quantity = limit then ⟨1, 1⟩ else ⟨0, 1⟩
  | .rejected => ⟨2, 0⟩

/-- The position after a run of trades. -/
def followTrades (start : Nat) (trades : List Nat) : Answer :=
  ⟨if trades.isEmpty then 0 else 1, incrementalPosition start trades⟩

def outcomeName (payload : Payload) (answer : Answer) : String :=
  ((outcomes payload)[answer.outcome]!).1

/-- JSON lines, as proptastic speaks today. -/
def jsonAnswer (payload : Payload) (line : String) : Except String Json := do
  let value ← (← Json.parse line).getArrVal? 0
  let answer ← match payload with
    | .order => do
      pure (decideOrder (← value.getObjValAs? Nat "position") (← value.getObjValAs? Nat "reserved")
        (← value.getObjValAs? Nat "quantity") (← value.getObjValAs? Nat "limit"))
    | .trades => do
      pure (followTrades (← value.getObjValAs? Nat "start")
        (← value.getObjValAs? (Array Nat) "trades").toList)
  let shown : Json := if payload == .order then Json.bool (answer.value = 1) else toJson answer.value
  return Json.mkObj [("outcome", outcomeName payload answer), ("answer", shown)]

/-- CBOR: the same values as JSON, in binary. -/
def cborAnswer (payload : Payload) (body : ByteArray) : Except String ByteArray := do
  let (values, _) ← Cbor.decode body 0
  let .array items := values | throw "the values aren't an array"
  let value := items[0]!
  let natAt (name : String) := Cbor.field value name >>= Cbor.nat
  let answer ← match payload with
    | .order => do
      pure (decideOrder (← natAt "position") (← natAt "reserved") (← natAt "quantity")
        (← natAt "limit"))
    | .trades => do
      let .array trades ← Cbor.field value "trades" | throw "trades isn't an array"
      pure (followTrades (← natAt "start") (← trades.toList.mapM Cbor.nat))
  let shown : Cbor.Value := if payload == .order then .bool (answer.value = 1) else .nat answer.value
  return Cbor.encode .empty (.map #[("outcome", .text (outcomeName payload answer)), ("answer", shown)])

/--
Protobuf: `Ask { Order order = 1 }` with `Order { sint64 position = 1; reserved = 2; quantity = 3;
limit = 4 }`, or `Ask { Trades trades = 1 }` with `Trades { sint64 start = 1; repeated sint64
trades = 2 }`; out, `Answer { uint32 outcome = 1; bool answer = 2 }` (`sint64` for trades).
-/
def protoAnswer (payload : Payload) (body : ByteArray) : Except String ByteArray := do
  let ask ← Proto.fields body 0 body.size
  let (start, length) := Proto.bytesField ask 1
  let message ← Proto.fields body start (start + length)
  let answer ← match payload with
    | .order => do
      pure (decideOrder (← Proto.natField message 1) (← Proto.natField message 2)
        (← Proto.natField message 3) (← Proto.natField message 4))
    | .trades => do
      let (first, count) := Proto.bytesField message 2
      let trades := Proto.packed body first (first + count)
      pure (followTrades (← Proto.natField message 1)
        (trades.toList.map fun trade => (Proto.unzigzag trade).toNat))
  let value := if payload == .order then answer.value else Proto.zigzag answer.value
  return Proto.pushVarintField (Proto.pushVarintField .empty 1 answer.outcome) 2 value

/--
SBE: template 1, an order's four `int64`s; template 2, `start` then a group of `int64` trades.
Out, template 3, `outcome` and `answer` as `uint8`s; template 4, `outcome` and an `int64`.
-/
def sbeAnswer (payload : Payload) (body : ByteArray) : Except String ByteArray := do
  let head ← Sbe.header body
  match payload with
  | .order =>
    if head.templateId ≠ 1 then throw s!"template {head.templateId} isn't an order"
    let answer := decideOrder (← Sbe.nat64 body 8) (← Sbe.nat64 body 16) (← Sbe.nat64 body 24)
      (← Sbe.nat64 body 32)
    return ((Sbe.pushHeader .empty 2 3).push (UInt8.ofNat answer.outcome)).push
      (UInt8.ofNat answer.value)
  | .trades =>
    if head.templateId ≠ 2 then throw s!"template {head.templateId} isn't trades"
    -- The group starts after the block as the sender sized it, so a newer sender's extra
    -- fields are skipped: SBE's rule for adding fields.
    let group := 8 + head.blockLength
    if group + 4 > body.size then throw "the trades group ends early"
    let entry := le body group 2
    let count := le body (group + 2) 2
    if group + 4 + count * entry > body.size then throw "the trades group ends early"
    let mut trades := Array.mkEmpty count
    for k in [0:count] do
      let trade := le64 body (group + 4 + k * entry) 8
      if trade >>> 63 = 1 then throw "a trade is negative"
      trades := trades.push trade.toNat
    let answer := followTrades (← Sbe.nat64 body 8) trades.toList
    return pushLe ((Sbe.pushHeader .empty 9 4).push (UInt8.ofNat answer.outcome)) answer.value 8

def respond (payload : Payload) : Format → ByteArray → Except String ByteArray
  | .cbor => cborAnswer payload
  | .proto => protoAnswer payload
  | .sbe => sbeAnswer payload
  | _ => fun _ => .error "not a binary protocol"

/-- The first line: the model's name, its cases, what it proved and the protocol after it. -/
def hello (payload : Payload) (protocol : String) : Json :=
  Json.mkObj
    [("model", if payload == .order then "Trading.reserve" else "Trading.incrementalPosition"),
     ("protocol", protocol),
     ("outcomes", Json.arr ((outcomes payload).toArray.map fun (name, about) =>
        Json.mkObj [("name", name), ("about", about)])),
     ("proved", Json.arr (if payload == .order
        then #["reserve_keeps_within", "reserve_rejects_only_breaches"]
        else #["incremental_is_full", "order_independent"]))]

partial def serveLines (payload : Payload) (stdin stdout : IO.FS.Stream) : IO Unit := do
  let line ← stdin.getLine
  if line.isEmpty then return
  let reply := match jsonAnswer payload line with
    | .ok json => json
    | .error message => Json.mkObj [("error", Json.str message)]
  stdout.putStrLn reply.compress
  stdout.flush
  serveLines payload stdin stdout

partial def serveFrames (payload : Payload) (format : Format) (stdin stdout : IO.FS.Stream) :
    IO Unit := do
  let some body ← readFrame stdin | return
  match respond payload format body with
  | .ok reply =>
    stdout.write (frame reply)
    stdout.flush
    serveFrames payload format stdin stdout
  | .error message => throw (IO.userError message)

partial def readLines (stdin : IO.FS.Stream) (acc : Array String := #[]) : IO (Array String) := do
  let line ← stdin.getLine
  if line.isEmpty then return acc
  readLines stdin (acc.push line)

partial def readFrames (stdin : IO.FS.Stream) (acc : Array ByteArray := #[]) :
    IO (Array ByteArray) := do
  let some body ← readFrame stdin | return acc
  readFrames stdin (acc.push body)

/-- Each request's values, decoded once, so `work` times the model alone. -/
def inputs (payload : Payload) (line : String) : Except String (Nat × Nat × Nat × Nat × List Nat) := do
  let value ← (← Json.parse line).getArrVal? 0
  match payload with
  | .order =>
    return (← value.getObjValAs? Nat "position", ← value.getObjValAs? Nat "reserved",
      ← value.getObjValAs? Nat "quantity", ← value.getObjValAs? Nat "limit", [])
  | .trades =>
    return (← value.getObjValAs? Nat "start", 0, 0, 0,
      (← value.getObjValAs? (Array Nat) "trades").toList)

def work (payload : Payload) : Nat × Nat × Nat × Nat × List Nat → Answer
  | (a, b, c, d, trades) => if payload == .order then decideOrder a b c d else followTrades a trades

/-- Times `calls` answers with no pipe; prints nanoseconds per call and a checksum. -/
def bench (payload : Payload) (format : Format) (calls : Nat) : IO Unit := do
  let stdin ← IO.getStdin
  let mut checksum := 0
  let mut started := 0
  if format == .json || format == .work then
    let lines ← readLines stdin
    let parsed ← IO.ofExcept (lines.mapM (inputs payload))
    started ← IO.monoNanosNow
    for i in [0:calls] do
      if format == .json then
        let reply := match jsonAnswer payload lines[i % lines.size]! with
          | .ok json => json.compress
          | .error message => message
        checksum := checksum + reply.length
      else
        checksum := checksum + (work payload parsed[i % parsed.size]!).value
  else
    let frames ← readFrames stdin
    started ← IO.monoNanosNow
    for i in [0:calls] do
      let reply ← IO.ofExcept (respond payload format frames[i % frames.size]!)
      checksum := checksum + reply.size
  let took ← IO.monoNanosNow
  IO.println s!"\{\"nsPerCall\":{(took - started) / calls},\"calls\":{calls},\"checksum\":{checksum}}"

def main (arguments : List String) : IO UInt32 := do
  let payload ← match arguments[0]? with
    | some "order" => pure Payload.order
    | some "trades" => pure Payload.trades
    | _ => throw (IO.userError "model-bench <order|trades> <json|cbor|proto|sbe|work> [bench N]")
  let (format, name) ← match arguments[1]? with
    | some "json" => pure (Format.json, "json")
    | some "cbor" => pure (Format.cbor, "cbor")
    | some "proto" => pure (Format.proto, "proto")
    | some "sbe" => pure (Format.sbe, "sbe")
    | some "work" => pure (Format.work, "work")
    | _ => throw (IO.userError "the protocol is json, cbor, proto, sbe or work")
  if arguments[2]? == some "bench" then
    bench payload format (arguments[3]?.bind String.toNat? |>.getD 100000)
    return 0
  let stdout ← IO.getStdout
  stdout.putStrLn (hello payload name).compress
  stdout.flush
  if format == .json then serveLines payload (← IO.getStdin) stdout
  else serveFrames payload format (← IO.getStdin) stdout
  return 0
