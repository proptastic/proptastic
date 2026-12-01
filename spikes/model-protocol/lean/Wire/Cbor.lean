import Wire.Bytes

/-!
CBOR (RFC 8949), the subset a model's values need: whole numbers, text, arrays, maps with text
keys, booleans and null. The same shapes as the JSON protocol, in binary: `[{"position": 80, …}]`
in, `{"outcome": "fits", "answer": true}` out.
-/

namespace Wire.Cbor

/-- A CBOR value. -/
inductive Value where
  | nat (n : Nat)
  /-- `-1 - n`, as CBOR writes a negative number. -/
  | neg (n : Nat)
  | text (s : String)
  | array (items : Array Value)
  | map (entries : Array (String × Value))
  | bool (b : Bool)
  | null
  deriving Inhabited

/-- A data item's head: its major type, its argument, and where what follows starts. -/
def head (bytes : ByteArray) (pos : Nat) : Except String (Nat × Nat × Nat) := do
  if pos ≥ bytes.size then throw "CBOR ends early"
  let first := bytes[pos]!.toNat
  let info := first % 32
  if info < 24 then return (first >>> 5, info, pos + 1)
  let width ← match info with
    | 24 => pure 1
    | 25 => pure 2
    | 26 => pure 4
    | 27 => pure 8
    | _ => throw s!"CBOR argument {info} isn't supported"
  if pos + 1 + width > bytes.size then throw "CBOR ends early"
  return (first >>> 5, be bytes (pos + 1) width, pos + 1 + width)

/-- The value at `pos`, and where the next starts. -/
partial def decode (bytes : ByteArray) (pos : Nat) : Except String (Value × Nat) := do
  let (major, arg, next) ← head bytes pos
  match major with
  | 0 => return (.nat arg, next)
  | 1 => return (.neg arg, next)
  | 3 =>
    match String.fromUTF8? (bytes.extract next (next + arg)) with
    | some text => return (.text text, next + arg)
    | none => throw "CBOR text isn't UTF-8"
  | 4 =>
    let mut items := #[]
    let mut at' := next
    for _ in [0:arg] do
      let (item, after) ← decode bytes at'
      items := items.push item
      at' := after
    return (.array items, at')
  | 5 =>
    let mut entries := #[]
    let mut at' := next
    for _ in [0:arg] do
      let (key, afterKey) ← decode bytes at'
      let .text name := key | throw "a CBOR map key isn't text"
      let (value, afterValue) ← decode bytes afterKey
      entries := entries.push (name, value)
      at' := afterValue
    return (.map entries, at')
  | 7 =>
    match arg with
    | 20 => return (.bool false, next)
    | 21 => return (.bool true, next)
    | 22 => return (.null, next)
    | _ => throw s!"CBOR simple value {arg} isn't supported"
  | _ => throw s!"CBOR major type {major} isn't supported"

/-- A head for `major` with argument `n`, in its shortest form. -/
def pushHead (out : ByteArray) (major n : Nat) : ByteArray :=
  let type := major <<< 5
  if n < 24 then out.push (UInt8.ofNat (type + n))
  else if n < 0x100 then pushBe (out.push (UInt8.ofNat (type + 24))) n 1
  else if n < 0x10000 then pushBe (out.push (UInt8.ofNat (type + 25))) n 2
  else if n < 0x100000000 then pushBe (out.push (UInt8.ofNat (type + 26))) n 4
  else pushBe (out.push (UInt8.ofNat (type + 27))) n 8

/-- `value` appended to `out`. -/
partial def encode (out : ByteArray) : Value → ByteArray
  | .nat n => pushHead out 0 n
  | .neg n => pushHead out 1 n
  | .text s => pushHead out 3 s.utf8ByteSize ++ s.toUTF8
  | .array items => items.foldl encode (pushHead out 4 items.size)
  | .map entries =>
    entries.foldl (fun bytes (key, value) => encode (encode bytes (.text key)) value)
      (pushHead out 5 entries.size)
  | .bool false => out.push 0xf4
  | .bool true => out.push 0xf5
  | .null => out.push 0xf6

/-- The entry named `name` in a map. -/
def field (value : Value) (name : String) : Except String Value :=
  match value with
  | .map entries =>
    match entries.find? (·.1 == name) with
    | some (_, found) => pure found
    | none => throw s!"no {name}"
  | _ => throw s!"{name}: not a map"

/-- A whole number, not below zero. -/
def nat : Value → Except String Nat
  | .nat n => pure n
  | _ => throw "not a whole number from zero up"

end Wire.Cbor
