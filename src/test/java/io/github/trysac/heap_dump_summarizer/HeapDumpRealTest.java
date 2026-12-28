package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.sun.management.HotSpotDiagnosticMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Parses a dump made by the running JVM with {@code HotSpotDiagnosticMXBean.dumpHeap}. */
@Timeout(300)
class HeapDumpRealTest {

  /** Fixture class whose instances are counted. */
  static final class Item {
    final int value;

    Item(int value) {
      this.value = value;
    }
  }

  private static final List<Item> KEEP = new ArrayList<>();

  @Test
  void reportsExactlyOneThousandInstancesOfTheFixtureClass(@TempDir Path dir) throws IOException {
    KEEP.clear();
    for (int i = 0; i < 1000; i++) {
      KEEP.add(new Item(i));
    }
    Path file = dir.resolve("real.hprof");
    HotSpotDiagnosticMXBean bean =
        ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
    bean.dumpHeap(file.toString(), true);
    HeapDump dump = HprofParser.parse(file);
    assertEquals(1000, dump.instanceCount(Item.class.getName()));
    assertFalse(LeakSuspects.find(dump, 3).isEmpty());
    assertFalse(dump.strings(5, 80).isEmpty());
    assertFalse(Summary.of(dump, 10, false).toText().isEmpty());
  }
}
