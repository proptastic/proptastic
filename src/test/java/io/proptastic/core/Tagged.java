package io.proptastic.core;

/// A record holding an array, as a domain of records draws one: a type of its own, not nested in a
/// test, so a pin naming it compiles against mutastic's renamed copy of the test too.
// a test's record may hold an array, and its pin line is what ArrayPinsTest tests
@SuppressWarnings("ArrayRecordComponent")
record Tagged(String[] tags) {}
