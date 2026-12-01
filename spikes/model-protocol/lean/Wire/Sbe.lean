import Wire.Bytes

/-!
Simple Binary Encoding's layout, by hand: an 8-byte message header (block length, template,
schema, version), a fixed block of little-endian fields, then repeating groups, each with a
4-byte dimension (entry length, count). `sbe-tool` generates this for Java, C++, C#, Go and Rust;
for Lean there's nothing to generate it, and the layout is simple enough to read by offset.
-/

namespace Wire.Sbe

/-- A message header: the block's length and which message, schema and version it is. -/
structure Header where
  blockLength : Nat
  templateId : Nat
  schemaId : Nat
  version : Nat

/-- The header at the start of `bytes`. -/
def header (bytes : ByteArray) : Except String Header := do
  if bytes.size < 8 then throw "an SBE message ends before its header does"
  return ⟨le bytes 0 2, le bytes 2 2, le bytes 4 2, le bytes 6 2⟩

/-- The `int64` at `pos` as a natural number; a negative one is an error. -/
def nat64 (bytes : ByteArray) (pos : Nat) : Except String Nat := do
  if pos + 8 > bytes.size then throw "an SBE field ends early"
  let n := le64 bytes pos 8
  if n >>> 63 = 1 then throw s!"the field at {pos} is negative"
  return n.toNat

/-- A header appended for `templateId` with a block of `blockLength`, schema 1, version 0. -/
def pushHeader (out : ByteArray) (blockLength templateId : Nat) : ByteArray :=
  pushLe (pushLe (pushLe (pushLe out blockLength 2) templateId 2) 1 2) 0 2

end Wire.Sbe
