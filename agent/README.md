# proptastic-agent

Switch points for `.threads(n)` in code written the plain way: `-javaagent:proptastic-agent.jar=com/example/`
on a JDK 24 or later test JVM. The guide is [Races in plain code](../docs/src/content/docs/guides/races-in-plain-code.mdx);
the rule is decision 65 in [contract/v1.json](../contract/v1.json).

- `io.proptastic.agent.Agent` is the premain, built for JDK 17 so it loads on any JDK a project
  can have. It picks the first `io.proptastic.agent.Rewriter` service that runs on the JDK it's
  in, and below 24 says none does; `OlderJdkTest` runs it on 17.
- `io.proptastic.agent.classfile.ClassFileRewriter`, in `src/classfile`, is the rewriter for JDK
  24 and later, on the JDK's own ClassFile API, built for 24.
- The rewritten code calls `io.proptastic.Points`, in the library: the one interface between the
  scheduler and any rewriter. With `;coverage`, `=com/example/;points,coverage`, it also calls
  `io.proptastic.Probes.hit(id)` at each probe, for fuzz (decision 66).

## The test kit

`src/test/java/io/proptastic/races` holds the races, written with no proptastic in them, and
`io.proptastic.agent.RacesTest` runs them with the agent rewriting that package. `io.proptastic.branches` holds code with known branches, which `CoverageTest` holds the probes to.
`io.proptastic.board` is a package rewritten whole, interfaces, records, a sealed hierarchy and
classes whose code makes their own subclasses, which `LoadingTest` loads in several orders, each in
a JVM of its own: every class loads, is rewritten and runs.
A rewriter for another JDK, as its own jar, passes the same kit: each race found the same way twice, as
`captures/<name>.txt` says, and the correct code passing. `./gradlew :proptastic-agent:test
-Pcaptures.write=true` writes the captures from a run; read the diff.
