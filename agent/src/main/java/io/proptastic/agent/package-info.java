/// The optional Java agent: it lets `.threads(n)` switch threads inside code that wasn't written
/// for it. Add it with `-javaagent`; a test calls nothing here.
@NullMarked
package io.proptastic.agent;

import org.jspecify.annotations.NullMarked;
