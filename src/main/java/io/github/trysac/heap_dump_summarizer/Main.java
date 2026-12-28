package io.github.trysac.heap_dump_summarizer;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Command line entry point: {@code heap-dump-summarizer FILE [--top N] [--json FILE]
 * [--show-strings]}.
 */
public final class Main {
  private static final int MAX_TOP = 1000;

  private Main() {}

  /**
   * Runs the program and exits with its status.
   *
   * @param args the command line arguments
   */
  public static void main(String[] args) {
    System.exit(run(args, System.out, System.err));
  }

  /**
   * Runs the program without exiting.
   *
   * @param args the command line arguments
   * @param out where the report goes
   * @param err where errors go
   * @return 0 on success, 1 for bad usage, 2 when the file is unreadable or not a dump
   */
  public static int run(String[] args, PrintStream out, PrintStream err) {
    Path file = null;
    Path json = null;
    int top = 10;
    boolean showStrings = false;
    int i = 0;
    while (i < args.length) {
      String a = args[i++];
      if (a.equals("--top")) {
        if (i >= args.length) {
          return usage(err);
        }
        try {
          top = Integer.parseInt(args[i++]);
        } catch (NumberFormatException e) {
          return usage(err);
        }
        if (top < 1 || top > MAX_TOP) {
          return usage(err);
        }
      } else if (a.equals("--json")) {
        if (i >= args.length) {
          return usage(err);
        }
        json = Path.of(args[i++]);
      } else if (a.equals("--show-strings")) {
        showStrings = true;
      } else if (a.startsWith("--") || file != null) {
        return usage(err);
      } else {
        file = Path.of(a);
      }
    }
    if (file == null) {
      return usage(err);
    }
    try {
      HeapDump dump = HprofParser.parse(file);
      Summary summary = Summary.of(dump, top, showStrings);
      out.print(summary.toText());
      if (json != null) {
        Files.writeString(json, summary.toJson(), StandardCharsets.UTF_8);
      }
      return 0;
    } catch (HprofFormatException e) {
      err.println("error: " + e.code() + ": " + e.getMessage());
      return 2;
    } catch (IOException e) {
      err.println("error: cannot read or write a file");
      return 2;
    }
  }

  private static int usage(PrintStream err) {
    err.println("usage: heap-dump-summarizer FILE [--top N] [--json FILE] [--show-strings]");
    return 1;
  }
}
