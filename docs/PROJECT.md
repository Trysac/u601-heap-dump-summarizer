# Project record

## Objective

Reads HPROF heap dumps from disk and reports the biggest classes, retained sizes, dominators and likely memory leaks in plain text. Opening a heap dump usually needs a desktop tool with more memory than the server that failed; this library indexes the file, computes what each object keeps alive and states in a few lines who holds the memory.

## Scope

- In scope: the public API described in [README.md](../README.md): `HprofParser`, `HeapDump`, `Dominators`, `LeakSuspects`, `Summary` and the command line `Main`.
- In scope: HPROF files with the header `JAVA PROFILE 1.0.2`, identifiers of 4 and 8 bytes, and files up to 2 GiB.
- Out of scope: a graphical view, queries over objects, Android dumps and comparing two dumps.
- Out of scope: dependencies beyond the JDK.

## Timeline

| Date | Event                                                 |
| ---- | ----------------------------------------------------- |
| 2026 | Repository created from the factory utility template. |

## Effort metrics

Measured values only; a value that has not been measured stays "pending measurement".

| Metric                  | Value               |
| ----------------------- | ------------------- |
| Tokens (input / output) | 341149 / 237831     |
| Hours (human)           | pending measurement |
| Cost (USD)              | 1.4380              |
