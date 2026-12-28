package io.github.trysac.heap_dump_summarizer;

/** Class description filled while parsing; internal to the library. */
final class ClassInfo {
  final int index;
  String name = "<unknown>";
  long nameId;
  long superId;
  long[] staticNameIds = new long[0];
  long[] staticValues = new long[0];
  String[] staticNames = new String[0];
  long[] fieldNameIds = new long[0];
  byte[] fieldTypes = new byte[0];
  String[] fieldNames = new String[0];
  int referentField = -1;

  ClassInfo(int index) {
    this.index = index;
  }
}
