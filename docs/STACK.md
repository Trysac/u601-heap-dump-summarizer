# Stack

## Used

| Tool | Why |
|---|---|
| Java 21 | The library is compiled and run with JDK 21; records, switch expressions and pattern-free switch arrows are used. |
| Maven | Builds the library and runs the tests (`mvn test`, `mvn package`). |
| JUnit 5 | Example-based tests, including parameterized tests. |
| jqwik | Property-based tests of the dominator computation. |
| JDK only | The library has no runtime dependencies; memory mapping uses `FileChannel`. |

## Discarded

| Tool | Why not |
|---|---|
| Third-party libraries | Not used: the library depends only on the JDK. |
