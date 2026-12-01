/-!
Bytes in and out, shared by every binary format: reading a whole frame from a stream, and
numbers in little- and big-endian order. A frame is four bytes of little-endian length, then the
body.
-/

namespace Wire

/-- Exactly `n` bytes, or fewer only where the stream ends. -/
partial def readExact (stream : IO.FS.Stream) (n : Nat) (got : ByteArray := .empty) :
    IO ByteArray := do
  if got.size ≥ n then return got
  let more ← stream.read (n - got.size).toUSize
  if more.isEmpty then return got
  readExact stream n (got ++ more)

/-
Numbers are put together in `UInt64`, not `Nat`: a `Nat` past 2^63 is a bignum, and the first
cut, in `Nat`, made SBE and Protobuf slower than Lean's own JSON parser.
-/

/-- The `width`-byte little-endian number at `pos`, as a `UInt64`. -/
@[inline] def le64 (bytes : ByteArray) (pos width : Nat) : UInt64 := Id.run do
  let mut n : UInt64 := 0
  for k in [0:width] do
    n := n ||| (bytes[pos + k]!.toUInt64 <<< (8 * k).toUInt64)
  return n

/-- The `width`-byte little-endian number at `pos`. -/
@[inline] def le (bytes : ByteArray) (pos width : Nat) : Nat :=
  (le64 bytes pos width).toNat

/-- The `width`-byte big-endian number at `pos`. -/
@[inline] def be (bytes : ByteArray) (pos width : Nat) : Nat := Id.run do
  let mut n : UInt64 := 0
  for k in [0:width] do
    n := (n <<< 8) ||| bytes[pos + k]!.toUInt64
  return n.toNat

/-- `n` appended as `width` little-endian bytes. -/
def pushLe (out : ByteArray) (n width : Nat) : ByteArray := Id.run do
  let mut bytes := out
  for k in [0:width] do
    bytes := bytes.push (UInt8.ofNat (n >>> (8 * k)))
  return bytes

/-- `n` appended as `width` big-endian bytes. -/
def pushBe (out : ByteArray) (n width : Nat) : ByteArray := Id.run do
  let mut bytes := out
  for k in [0:width] do
    bytes := bytes.push (UInt8.ofNat (n >>> (8 * (width - 1 - k))))
  return bytes

/-- `body` framed: its length, then it. -/
def frame (body : ByteArray) : ByteArray :=
  pushLe .empty body.size 4 ++ body

/-- The next frame's body, or none where the stream ends. -/
def readFrame (stream : IO.FS.Stream) : IO (Option ByteArray) := do
  let head ← readExact stream 4
  if head.size < 4 then return none
  return some (← readExact stream (le head 0 4))

end Wire
