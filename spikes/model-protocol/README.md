# Spike: binary protocols for talking to models

Not for merging. Does JSON lines cost `.follows(model)` anything worth fixing, and would CBOR,
Protobuf or SBE be better? The report, with the numbers and the recommendation, is in the vault:
"Proptastic model protocol spike".

- `lean/`: the walkthrough's trading model (`Trading.lean`, unchanged) serving each protocol.
  The binary codecs are written by hand in `Wire/`, as Lean has none.
- `rust/`: a trivial `command(…)` model, the same decision with each format's usual Rust library,
  plus `floor`, which answers without decoding: the pipe's own cost.
- `java/`: proptastic's side. Each codec starts from `Json.plain`'s values, as `Model` does, and
  is written by hand with no dependency. `ShippedModel` drives the shipped `Model.Running`.
- `run.sh`: builds everything and writes every measurement to `results/`.

The handshake stays a JSON line in every protocol, with `"protocol": "cbor"` (or `proto`, `sbe`)
naming what follows. After it, binary replies are frames: four bytes of little-endian length,
then the body.

Pinned: Lean 4.36.0 (core only), Rust 1.100.0 with serde 1.0.228, serde_json 1.0.145,
ciborium 0.2.2 and prost 0.14.4; Temurin JDK 17.0.20.1 for the bench; proptastic at 8fa05ab.
