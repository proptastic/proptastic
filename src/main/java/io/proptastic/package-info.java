/// Property-based testing inside a plain test: say what must hold for every input, and proptastic
/// finds one where it doesn't, shrunk to the smallest. Start from [io.proptastic.Proptastic]: it
/// has `forAll` and the domains it draws from. The other types here are what they return.
@NullMarked
package io.proptastic;

import org.jspecify.annotations.NullMarked;
