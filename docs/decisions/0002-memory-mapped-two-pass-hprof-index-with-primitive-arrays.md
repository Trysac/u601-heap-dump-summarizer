# Memory-mapped two-pass HPROF index with primitive arrays

Status: accepted (generated, pending human review)

## Context

Heap dumps are often larger than the memory of the machine that analyses them, and the report needs retained sizes and dominators over millions of objects.

## Decision

Map the file read-only and parse it in two passes. Keep only primitive arrays (ids, class indexes, shallow sizes, offsets, compressed reference lists) in memory and compute dominators with an iterative algorithm and an explicit stack. Read string contents lazily from the mapped file and only on request.

## Consequences

Memory is about 24 bytes per object plus 4 per reference and no recursion limits apply. Files are limited to 2 GiB because of the single mapping, and id lookups after parsing are linear scans, acceptable for the few objects that are reported.
