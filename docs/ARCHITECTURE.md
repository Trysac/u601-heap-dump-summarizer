# Architecture

`HprofParser` maps the file and reads it in two passes. Pass one collects strings, class names and class layouts (fields, static fields, superclass). Pass two creates one index entry per object (identifier, class index, shallow size, file offset) and the references between objects. A temporary open-addressing map (`LongIntMap`) resolves identifiers to indexes and is dropped after the build, so `HeapDump` keeps primitive arrays only; object data stays in the memory-mapped file.

`Dominators` runs the iterative algorithm of Cooper, Harvey and Kennedy over a graph in compressed form, with an explicit stack instead of recursion, so long linked structures cannot overflow the call stack. `HeapDump.dominators()` adds a super root that points to every GC root and every class object, and caches the result. Retained sizes are accumulated over the dominator tree.

`LeakSuspects` ranks objects by retained size using a bounded priority queue, hides a child that keeps at least 90 percent of what its parent keeps, and finds the path from a class (static field) or a root by breadth-first search. `Summary` renders plain text or JSON. `Main` is the command line.

Limits: files up to 2 GiB, identifier sizes 4 and 8, names read up to 1,024 bytes, superclass chains followed to depth 1000. Errors are `HprofFormatException` with code `HPROF_FORMAT`.
