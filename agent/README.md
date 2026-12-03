# proptastic-agent

Switch points for `.threads(n)` in code written the plain way: `-javaagent:proptastic-agent.jar=com/example/`
on a JDK 24 or later test JVM. The guide is [Races in plain code](../docs/src/content/docs/races-in-plain-code.mdx);
the rule is decision 64 in [contract/v1.json](../contract/v1.json).

- `io.proptastic.agent.Agent` is the premain. It picks the first `io.proptastic.agent.Rewriter`
  service that runs on the JDK it's in.
- `io.proptastic.agent.classfile.ClassFileRewriter` is the rewriter for JDK 24 and later, on the
  JDK's own ClassFile API.
- The rewritten code calls `io.proptastic.Points`, in the library: the one interface between the
  scheduler and any rewriter.

## The test kit

`src/test/java/io/proptastic/races` holds the races, written with no proptastic in them, and
`io.proptastic.agent.RacesTest` runs them with the agent rewriting that package. A rewriter for
another JDK, as its own jar, passes the same kit: each race found the same way twice, as
`captures/<name>.txt` says, and the correct code passing. `./gradlew :proptastic-agent:test
-Pcaptures.write=true` writes the captures from a run; read the diff.
