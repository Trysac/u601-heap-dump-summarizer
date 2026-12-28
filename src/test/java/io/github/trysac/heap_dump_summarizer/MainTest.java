package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Tests of the command line. */
@Timeout(120)
class MainTest {

  private record Result(int code, String out, String err) {}

  private static Result run(String... args) {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    ByteArrayOutputStream e = new ByteArrayOutputStream();
    int code;
    try (PrintStream po = new PrintStream(o, true, StandardCharsets.UTF_8);
        PrintStream pe = new PrintStream(e, true, StandardCharsets.UTF_8)) {
      code = Main.run(args, po, pe);
    }
    return new Result(code, o.toString(StandardCharsets.UTF_8), e.toString(StandardCharsets.UTF_8));
  }

  @Test
  void summarizesADumpAndWritesJson(@TempDir Path dir) throws IOException {
    Path dump = dir.resolve("app.hprof");
    Files.write(dump, HprofBuilder.standard(8));
    Path json = dir.resolve("out.json");
    Result r = run(dump.toString(), "--top", "10", "--json", json.toString());
    assertEquals(0, r.code());
    assertTrue(r.out().contains("Node"));
    assertTrue(Files.readString(json).contains("\"objects\":6"));
  }

  @Test
  void showStringsIsOptIn(@TempDir Path dir) throws IOException {
    Path dump = dir.resolve("s.hprof");
    Files.write(dump, HprofBuilder.strings());
    assertTrue(!run(dump.toString()).out().contains("hunter2"));
    assertTrue(run(dump.toString(), "--show-strings").out().contains("hunter2"));
  }

  @Test
  void badUsageExitsWithOne() {
    assertEquals(1, run().code());
    assertEquals(1, run("a.hprof", "b.hprof").code());
    assertEquals(1, run("--bogus").code());
    assertEquals(1, run("a.hprof", "--top").code());
    assertEquals(1, run("a.hprof", "--top", "x").code());
    assertEquals(1, run("a.hprof", "--top", "0").code());
    assertEquals(1, run("a.hprof", "--json").code());
  }

  @Test
  void aFileThatIsNotADumpExitsWithTwo(@TempDir Path dir) throws IOException {
    Path text = dir.resolve("notes.txt");
    Files.writeString(text, "this is not a heap dump");
    Result r = run(text.toString());
    assertEquals(2, r.code());
    assertTrue(r.err().contains("HPROF_FORMAT"));
    assertEquals(2, run(dir.resolve("missing.hprof").toString()).code());
  }

  private static Result process(String... args)
      throws IOException, InterruptedException, URISyntaxException {
    Path classes = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.add("-cp");
    command.add(classes.toString());
    command.add(Main.class.getName());
    command.addAll(List.of(args));
    Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
    String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertTrue(p.waitFor(60, TimeUnit.SECONDS));
    return new Result(p.exitValue(), output, "");
  }

  @Test
  @org.junit.jupiter.api.DisplayName("heap-dump-summarizer app.hprof --top 10 --json out.json")
  void theBuiltProgramRunsAsASeparateProcess(@TempDir Path dir) throws Exception {
    Path dump = dir.resolve("app.hprof");
    Files.write(dump, HprofBuilder.standard(4));
    Path json = dir.resolve("out.json");
    Result ok = process(dump.toString(), "--top", "10", "--json", json.toString());
    assertEquals(0, ok.code());
    assertTrue(ok.out().contains("Heap dump summary"));
    assertTrue(Files.readString(json).contains("\"objects\":6"));
    Path text = dir.resolve("plain.txt");
    Files.writeString(text, "not a dump");
    assertEquals(2, process(text.toString()).code());
  }
}
