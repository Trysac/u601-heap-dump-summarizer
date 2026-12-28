# Testing

## Running

```sh
mvn test
```

## Test files

All tests live in `src/test/java/io/github/trysac/heap_dump_summarizer/`.

- `DominatorsTest.java`: the dominator tree and retained sizes of a fixed graph; 500 random graphs of up to 12 nodes from a fixed seed, compared with a simple version that removes each node and checks what remains reachable; a linked list of 200,000 nodes, which must finish without a stack overflow; unreachable nodes; rejection of invalid graph arrays.
- `DominatorsPropertiesTest.java`: a jqwik property that the root retains the shallow sizes of every reachable node.
- `HprofParserTest.java`: parsing of hand-written binary fixtures with 4 and 8 byte identifiers, covering the header, string, class, instance, object array and primitive array records, and the error cases.
- `HeapDumpRealTest.java`: writes a real dump with `HotSpotDiagnosticMXBean.dumpHeap` and checks that 1000 instances of a fixture class are counted.
- `LeakSuspectsTest.java`, `SummaryTest.java`, `MainTest.java`: leak suspects, report rendering and the command line.
- `HprofBuilder.java` and `TestGraphs.java`: helpers that write the binary fixtures and build test graphs; they contain no tests.

## Conventions

- Tests exercise the public API and assert returned values and thrown exceptions with their messages.
- Tests use no network and no wall clock.
