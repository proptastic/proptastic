import Wire.Bytes

/-!
Protocol Buffers' wire format, by hand: Lean has no Protobuf library and no `protoc` plugin, so
a model reads the fields it knows by number. Varints, zigzag for `sint64`, length-delimited
nested messages and packed repeated fields; a field that's absent reads as zero, as proto3 says.
-/

namespace Wire.Proto

/-- The varint at `pos`, and where the next field starts. -/
partial def varint (bytes : ByteArray) (pos : Nat) (shift acc : Nat := 0) :
    Except String (Nat × Nat) :=
  if pos ≥ bytes.size then .error "a varint ends early"
  else
    let byte := bytes[pos]!.toNat
    let acc := acc ||| ((byte % 128) <<< shift)
    if byte < 128 then .ok (acc, pos + 1) else varint bytes (pos + 1) (shift + 7) acc

/-- A `sint64` as written: zigzag, so small negatives stay small. -/
def unzigzag (n : Nat) : Int :=
  if n % 2 = 0 then (n / 2 : Nat) else -((n + 1) / 2 : Nat)

/-- A field as read: a varint, or a length-delimited run of bytes. -/
inductive Field where
  | varint (number value : Nat)
  | bytes (number start length : Nat)

/-- The fields of the message between `start` and `stop`. -/
partial def fields (bytes : ByteArray) (start stop : Nat) (acc : Array Field := #[]) :
    Except String (Array Field) := do
  if start ≥ stop then return acc
  let (tag, at') ← varint bytes start
  match tag % 8 with
  | 0 =>
    let (value, next) ← varint bytes at'
    fields bytes next stop (acc.push (.varint (tag >>> 3) value))
  | 2 =>
    let (length, next) ← varint bytes at'
    fields bytes (next + length) stop (acc.push (.bytes (tag >>> 3) next length))
  | wire => throw s!"wire type {wire} isn't supported"

/-- Field `number` as a varint, zero where it's absent. -/
def varintField (fields : Array Field) (number : Nat) : Nat :=
  fields.findSome? (fun | .varint n value => if n = number then some value else none
                        | _ => none) |>.getD 0

/-- Field `number`'s bytes, as start and length, empty where it's absent. -/
def bytesField (fields : Array Field) (number : Nat) : Nat × Nat :=
  fields.findSome? (fun | .bytes n start length => if n = number then some (start, length) else none
                        | _ => none) |>.getD (0, 0)

/-- A `sint64` field as a natural number; a negative one is an error. -/
def natField (fields : Array Field) (number : Nat) : Except String Nat :=
  match unzigzag (varintField fields number) with
  | .ofNat n => pure n
  | _ => throw s!"field {number} is negative"

/--
The packed varints between `pos` and `stop`, in one tight loop: a byte at a time into a `UInt64`,
with no tuple or `Except` per number, which the first cut spent most of its time on.
-/
partial def packed (bytes : ByteArray) (pos stop : Nat) (acc : Array Nat := #[])
    (current : UInt64 := 0) (shift : UInt64 := 0) : Array Nat :=
  if pos ≥ stop then acc
  else
    let byte := bytes[pos]!
    let current := current ||| ((byte &&& 0x7f).toUInt64 <<< shift)
    if byte < 0x80 then packed bytes (pos + 1) stop (acc.push current.toNat) 0 0
    else packed bytes (pos + 1) stop acc current (shift + 7)

/-- `n` appended as a varint. -/
partial def pushVarint (out : ByteArray) (n : Nat) : ByteArray :=
  if n < 128 then out.push (UInt8.ofNat n)
  else pushVarint (out.push (UInt8.ofNat (n % 128 + 128))) (n >>> 7)

/-- A varint field, left out when it's zero, as proto3 writes it. -/
def pushVarintField (out : ByteArray) (number value : Nat) : ByteArray :=
  if value = 0 then out else pushVarint (pushVarint out (number <<< 3)) value

/-- A natural number as a `sint64`, zigzagged. -/
def zigzag (n : Nat) : Nat := 2 * n

end Wire.Proto
