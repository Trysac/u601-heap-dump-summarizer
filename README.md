# heap-dump-summarizer

Reads HPROF heap dumps from disk and reports the biggest classes, retained sizes, dominators and likely memory leaks in plain text. The file is memory-mapped and indexed, so object data is not loaded into the process, and a large dump can be summarized on a machine with less memory than the one that produced it.

## Install

The package is not published to a registry. Build from the repository with JDK 21 and Maven:

```
git clone https://github.com/Trysac/u601-heap-dump-summarizer.git
cd u601-heap-dump-summarizer
mvn -q package -DskipTests
```

The Maven coordinates are `io.github.trysac:heap-dump-summarizer`. The library uses only the JDK.

## Usage

Command line:

```
java -cp target/classes io.github.trysac.heap_dump_summarizer.Main app.hprof --top 10 --json out.json
```

As a library:

```java
import io.github.trysac.heap_dump_summarizer.HprofParser;
import io.github.trysac.heap_dump_summarizer.Summary;
import java.nio.file.Path;

public class Demo {
  public static void main(String[] args) throws Exception {
    System.out.print(Summary.of(HprofParser.parse(Path.of(args[0])), 10, false).toText());
  }
}
```

## Public API

- `HprofParser.parse(Path)` maps the file and returns a `HeapDump`. It throws `IOException` when the file cannot be read and `HprofFormatException` when the content is not a valid dump.
- `HprofParser.parse(byte[])` does the same for a dump held in memory.
- `HeapDump` offers `objectCount()`, `idSize()`, `totalShallowBytes()`, `bytesPerObject()`, `indexBytes()`, `classStats()`, `instanceCount(String)`, `className(int)`, `shallowSize(int)`, `isClassObject(int)`, `indexOfId(long)`, `strings(int, int)` and `dominators()`. It is not thread-safe.
- `Dominators.compute(...)` builds a dominator tree from a graph in compressed form. It throws `IllegalArgumentException` when the arrays do not describe a valid graph. `idom(node)` returns -1 for the root and for unreachable nodes; `retained(node)` returns the shallow sizes of the node and everything it dominates; `reachable(node)` tells whether the root reaches the node.
- `LeakSuspects.find(dump, limit)` returns suspects, biggest retained size first, each with its class name, retained bytes, percent of the heap and the path from a class or a GC root. The limit must be at least 1. A child that keeps at least 90 percent of what its parent keeps is not reported separately.
- `Summary.of(dump, top, showStrings)` builds a report; `toText()` and `toJson()` render it. `top` must be at least 1.
- Errors: `HprofFormatException` extends `IllegalArgumentException`. Its `code()` returns `HPROF_FORMAT`, and `tag()` and `offset()` locate the problem. It is thrown for a bad header, an identifier size other than 4 or 8, truncated data, an unknown heap record tag, an unknown basic type, and files larger than 2 GiB.

Command line options: `--top N` (1 to 1000, default 10), `--json FILE`, `--show-strings`. Exit codes: 0 success, 1 bad usage, 2 the file is unreadable or not a dump.

## Limits

- Files up to 2 GiB (`Integer.MAX_VALUE` bytes).
- Identifier sizes of 4 and 8 bytes only.
- Class and field names are read up to 1,024 bytes.
- The index keeps about 24 bytes per object plus 4 bytes per reference.
- Superclass chains are followed to a depth of 1000.

## Shallow size rule

An instance is 16 bytes of header plus its field bytes; an array is 16 bytes of header plus length times element size (object references use the identifier size of the dump). Every size is rounded up to a multiple of 8. An `int[10]` is 16 + 40 = 56 bytes. Class objects count as 0.

## Privacy

String contents are not printed unless `--show-strings` is given, because a dump can hold passwords. With that option the first 80 characters of some strings are printed, and control characters are replaced by ?.

## Weak references

The `referent` field of `java.lang.ref.Reference` and its subclasses (weak, soft and phantom references) is not followed, so the referent is not kept alive by the reference.

## How to verify

```
mvn test
```

The real dump used by the tests is written by the running JVM with `HotSpotDiagnosticMXBean.dumpHeap`; it was made with JDK 21 (HotSpot).

## Security

See [docs/SECURITY.md](docs/SECURITY.md) for the threat model and its limits.
