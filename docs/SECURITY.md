# Security notes

## Threat model

`io.github.trysac:heap-dump-summarizer` is a library and a command line program that read one local file. It uses no network and no remote service, and it uses only the JDK. The input file is untrusted: it may be truncated, malformed or crafted.

Defended:

- Every read is bounds-checked against the segment and file length; a truncated file ends with `HprofFormatException` (code `HPROF_FORMAT`) and does not loop.
- Files larger than 2 GiB are rejected before mapping.
- Identifier sizes other than 4 and 8, unknown heap record tags and unknown basic types are rejected.
- Class and field names are read up to 1,024 bytes; superclass chains are followed to a depth of 1000.
- The dominator computation uses no recursion, so deep object graphs cannot overflow the stack.
- String contents are not printed unless `--show-strings` is given, because a dump can contain passwords.
- Exception messages describe the problem and the offset; they do not contain file contents.
- No serialization of untrusted bytes, no shell and no dynamic code loading.

Not defended:

- A crafted dump can make the index large: it keeps about 24 bytes per object plus 4 bytes per reference, and dominator computation allocates arrays of the object count. Callers must limit the memory of the process themselves.
- The file is memory-mapped. If another process truncates or changes it while it is mapped, reads can fail or return changed data.
- A malformed but structurally valid dump can produce misleading sizes or paths; the tool does not verify the dump against the producing JVM.
- Command line paths and the JSON output are written as given; the tool does not sanitize paths or restrict where the `--json` file goes.
- String samples printed with `--show-strings` are not redacted.

## Publishing

The package is not published to a registry. Releases are not uploaded from this repository, and no signing key or registry credential is stored in it.
