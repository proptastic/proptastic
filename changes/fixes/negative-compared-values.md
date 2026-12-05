- **A fuzz search uses a negative value the code compares with.** Java compares a byte signed, so
  `bytes[0] != (byte) 0xCA` compares with -54, which a search's compared values never put into an
  input: no byte's choice holds -54 as it is. A negative value now goes into a choice a byte, short,
  int or long wide as the bits it has there, -54 as `CA`. Five guided searches of a reader that
  checks its magic bytes this way found its bug in none of 50,000 tries each; now all five do, in
  2,346 to 8,080 tries.
