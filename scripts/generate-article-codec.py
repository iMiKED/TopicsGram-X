#!/usr/bin/env python3
"""Generate the bounded, reflection-free article snapshot codec from pinned TdApi.java.

Run from any directory. The generated source is checked in, so Python is not a
build/runtime dependency. Only the transitive closure of the roots below is used.
"""
import argparse
import hashlib
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument(
  "--source",
  type=Path,
  default=ROOT / "tdlib/src/main/java/org/drinkless/tdlib/TdApi.java"
)
parser.add_argument("--check", action="store_true", help="Check without writing generated code")
args = parser.parse_args()
SOURCE = args.source
DEST = ROOT / "app/src/main/java/org/thunderdog/challegram/data/article/ArticleCodec.java"

# Pin the field layout and the wire IDs independently for each published writer.
LEGACY_SCHEMA = "af52186ba824bc43c04023ab301ea9a298ee929fd532d2fb44fc9eaec8bbb68f"
LEGACY_CONSTRUCTORS_HASH = "b5553a0e330475175398ec7f7ef8bd6e1ef40630e58897cc0e5ac0f47315887d"
SCHEMA_1826 = "6c90532b6d9c78c56d1723866d7d495d4a54cb87444c38cfbdcfbe76de0e6333"
CONSTRUCTORS_1826_HASH = "b78a97a9dd42431d72c45539d7ea9d8e047b45b2ce624726b4cc64110554c22e"
CURRENT_SCHEMA = "d53a19ad244ba38d4cf5888dd2c91da2ca48daefa32cc9cf4ed05b99122a76f6"
CURRENT_CONSTRUCTORS_HASH = "4d1b67547dc552d2500a73ceeb0e360027308809ceb22fedd66f4a6cb23840b1"
TEXT_QUOTES = {
  "InputPageBlockExpandableBlockQuote": -1893880215,
  "PageBlockExpandableBlockQuote": -936479389,
}
TRANSFER_1826 = -1697768710
TOKEN_CONSTRUCTORS = {
  "InternalLinkTypePublicChat": (1769614592, -1978459296),
  "InternalLinkTypeUserPhoneNumber": (273398536, 1068134051),
  "InternalLinkTypeUserToken": (-1462248615, -1224824778)
}
# Present since 1826, but not in the frozen 281-constructor codec.
ADDED_IN_1826 = {
  "InternalLinkTypeTonConnect",
  "InternalLinkTypeTonWalletTransfer",
  "ProxyTypeWeb",
  "RichTextTonAddress",
  "TextEntityTypeTonAddress",
  "TonConnectConnectItemAddress",
  "TonConnectConnectItemProof",
  "TonConnectConnectRequest",
  "TonWalletTransferReceiverAddress",
  "TonWalletTransferReceiverUser"
}
text = SOURCE.read_text(encoding="utf-8")
source_commit = re.search(r'GIT_COMMIT_HASH = "([0-9a-f]+)";', text)[1]
classes = {}
constructor_ids = {}
matches = list(re.finditer(r"^    public (?:abstract )?static class (\w+)(?:<[^\n]+?>)? extends ([\w<>]+) \{", text, re.M))
for i, match in enumerate(matches):
    body = text[match.end():matches[i + 1].start() if i + 1 < len(matches) else len(text)]
    fields = re.findall(r"^        (?:@\w+\s+)*public (?:@\w+\s+)*([\w\[\]]+) (\w+);$", body, re.M)
    constructors = re.findall(r"^        public " + match[1] + r"\(([^)]*)\)", body, re.M)
    expected = max((len(c.split(",")) if c.strip() else 0 for c in constructors), default=0)
    if expected != len(fields):
        raise ValueError(f"Field/constructor mismatch in {match[1]}: {len(fields)} != {expected}")
    classes[match[1]] = (match[2], fields, "abstract" in match[0])
    constructor = re.search(r"public static final int CONSTRUCTOR = (-?\d+);", body)
    if constructor:
      constructor_ids[match[1]] = int(constructor[1])

primitive = {"boolean": "Boolean", "int": "Int", "long": "Long", "double": "Double", "byte": "Byte"}
pending = ["RichMessage", "InputRichMessage"]
selected = set()
while pending:
    name = pending.pop().replace("[]", "")
    if name in primitive or name == "String" or name in selected:
        continue
    if name not in classes:
        raise ValueError("Unknown type: " + name)
    selected.add(name)
    base, fields, abstract = classes[name]
    if abstract:
        # User-account articles use structured blocks. Including bot-only text
        # sources would pull the entire InputMessageContent API into this codec.
        pending.extend(["RichMessageSourceBlocks"] if name == "RichMessageSource" else
                       (n for n, (b, _, _) in classes.items() if b == name))
    else:
        pending.extend(t for t, _ in fields)
concrete = sorted(n for n in selected if not classes[n][2])

def verify_model(fields, ids, expected_schema, expected_ids):
  names = sorted(fields)
  schema = "\n".join(n + repr(fields[n]) for n in names)
  constructors = "\n".join(f"{n}:{ids[n]}" for n in names)
  if (hashlib.sha256(schema.encode()).hexdigest() != expected_schema or
      hashlib.sha256(constructors.encode()).hexdigest() != expected_ids):
    raise ValueError("TDLib changed beyond the supported ART1 migration; review compatibility first")

# Reverse only the reviewed deltas, verifying both historical models before generating.
fields = {n: classes[n][1] for n in concrete}
ids = constructor_ids.copy()
verify_model(fields, ids, CURRENT_SCHEMA, CURRENT_CONSTRUCTORS_HASH)
del fields["InternalLinkTypeBotInvite"]
for name, old_id in TEXT_QUOTES.items():
  fields[name] = [("RichText", "text"), ("RichText", "credit")]
  ids[name] = old_id
ids["InternalLinkTypeTonWalletTransfer"] = TRANSFER_1826
verify_model(fields, ids, SCHEMA_1826, CONSTRUCTORS_1826_HASH)

for name in ADDED_IN_1826:
  del fields[name]
for name, (old_id, current_id) in TOKEN_CONSTRUCTORS.items():
  if (constructor_ids.get(name) != current_id or
      classes[name][1][-1:] != [("String", "unpaidMessagesToken")]):
    raise ValueError("Expected stock unpaidMessagesToken model in " + name)
  fields[name] = fields[name][:-1]
  ids[name] = old_id
verify_model(fields, ids, LEGACY_SCHEMA, LEGACY_CONSTRUCTORS_HASH)

header = '''/*
 * This file is a part of Telegram X.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Generated by scripts/generate-article-codec.py. Do not edit the switch tables.
 * TDLib source model: SOURCE_COMMIT.
 * ART1 1826 model: 4c6377aa7386c39217878a9a56d581922ad37ca4 (text quotes, old transfer ID).
 * Legacy ART1 model: c15d3f5a5de6e3ba5839822c451152e5e18bb700 (frozen test fixtures).
 */
package org.thunderdog.challegram.data.article;

import org.drinkless.tdlib.TdApi;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;

/** Versioned local snapshots; never used as a network protocol or Java serialization. */
public final class ArticleCodec {
  private ArticleCodec () { }
  private static final int MAGIC = 0x41525431;
  private static final int MAX_BYTES = 16 * 1024 * 1024;
  private static final int MAX_ITEMS = 100000;
  private static final int MAX_DEPTH = 128;
  private static final Charset UTF8 = Charset.forName("UTF-8");
  public static final String SCHEMA = "SCHEMA_HASH";
  private static final String SCHEMA_1826 = "HASH_1826";
  private static final String LEGACY_SCHEMA = "LEGACY_SCHEMA_HASH";

  private enum Version { LEGACY, V1826, CURRENT }

  private static final class Budget {
    final Version version;
    int items;

    Budget () {
      this(Version.CURRENT);
    }

    Budget (Version version) {
      this.version = version;
    }

    void enter (int depth) throws IOException {
      if (depth > MAX_DEPTH || ++items > MAX_ITEMS) throw new IOException("Article snapshot exceeds structural limits");
    }
  }

  public static byte[] encode (TdApi.Object value) {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      DataOutputStream out = new DataOutputStream(new FilterOutputStream(bytes) {
        private int size;
        private void count (int length) throws IOException {
          if (length > MAX_BYTES - size) throw new IOException("Article snapshot is too large");
          size += length;
        }
        @Override public void write (int b) throws IOException { count(1); this.out.write(b); }
        @Override public void write (byte[] b, int offset, int length) throws IOException { count(length); this.out.write(b, offset, length); }
      });
      out.writeInt(MAGIC);
      out.writeUTF(SCHEMA);
      write(out, value, 0, new Budget());
      out.flush();
      return bytes.toByteArray();
    } catch (IOException e) {
      throw new IllegalArgumentException("Cannot snapshot article", e);
    }
  }

  public static TdApi.Object decode (byte[] bytes) throws IOException {
    if (bytes == null || bytes.length > MAX_BYTES) {
      throw new IOException("Invalid article snapshot size");
    }
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    if (in.readInt() != MAGIC) {
      throw new IOException("Unsupported article snapshot version");
    }
    String schema = in.readUTF();
    Version version;
    if (SCHEMA.equals(schema)) {
      version = Version.CURRENT;
    } else if (SCHEMA_1826.equals(schema)) {
      version = Version.V1826;
    } else if (LEGACY_SCHEMA.equals(schema)) {
      version = Version.LEGACY;
    } else {
      throw new IOException("Unsupported article snapshot version");
    }
    try {
      TdApi.Object result = read(in, 0, new Budget(version));
      if (in.available() != 0) {
        throw new IOException("Trailing article snapshot data");
      }
      return result;
    } catch (ClassCastException e) {
      throw new IOException("Invalid article snapshot field type", e);
    }
  }

  public static <T extends TdApi.Object> T copy (T value, Class<T> type) {
    try { return type.cast(decode(encode(value))); }
    catch (IOException e) { throw new IllegalArgumentException("Invalid article snapshot", e); }
  }

  private static int length (DataInputStream in) throws IOException {
    int length = in.readInt();
    if (length < -1 || length > MAX_ITEMS || length > in.available()) throw new IOException("Invalid article array length");
    return length;
  }

  private static void writeString (DataOutputStream out, String value) throws IOException {
    if (value == null) { out.writeInt(-1); return; }
    ByteBuffer buffer = UTF8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).encode(CharBuffer.wrap(value));
    int size = buffer.remaining();
    if (size > MAX_BYTES) throw new IOException("Article string is too large");
    out.writeInt(size);
    if (buffer.hasArray()) out.write(buffer.array(), buffer.arrayOffset() + buffer.position(), size);
    else while (buffer.hasRemaining()) out.writeByte(buffer.get());
  }

  private static String readString (DataInputStream in) throws IOException {
    int size = in.readInt();
    if (size == -1) return null;
    if (size < 0 || size > MAX_BYTES || size > in.available()) throw new IOException("Invalid article string size");
    byte[] bytes = new byte[size];
    in.readFully(bytes);
    return UTF8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
  }

  private static void write (DataOutputStream out, TdApi.Object value, int depth, Budget budget) throws IOException {
    budget.enter(depth);
    if (value == null) { out.writeInt(0); return; }
    out.writeInt(value.getConstructor());
    switch (value.getConstructor()) {
'''.replace("LEGACY_SCHEMA_HASH", LEGACY_SCHEMA).replace("HASH_1826", SCHEMA_1826).replace("SCHEMA_HASH", CURRENT_SCHEMA).replace(
  "SOURCE_COMMIT", source_commit
)

def java_type(t):
    base = t.replace("[]", "")
    return t if base in primitive or base == "String" else "TdApi." + t

def write_field(t, expr, indent, level=0):
    if t.endswith("[]"):
        idx = "i" + str(level)
        return [indent + f"out.writeInt({expr} == null ? -1 : {expr}.length);",
                indent + f"if ({expr} != null) {{",
                indent + f"  if ({expr}.length > MAX_ITEMS) {{",
                indent + '    throw new IOException("Article array is too large");',
                indent + "  }",
                indent + f"  for (int {idx} = 0; {idx} < {expr}.length; {idx}++) {{"] + write_field(t[:-2], f"{expr}[{idx}]", indent + "    ", level + 1) + [indent + "  }", indent + "}"]
    if t == "String": return [indent + f"writeString(out, {expr});"]
    if t in primitive: return [indent + f"out.write{primitive[t]}({expr});"]
    return [indent + f"write(out, {expr}, depth + 1, budget);"]

def read_field(t, expr, indent, level=0):
    if t.endswith("[]"):
        idx, size = "i" + str(level), "n" + str(level)
        allocation = java_type(t).replace("[]", "[" + size + "]", 1)
        return [indent + "{", indent + f"  int {size} = length(in);",
                indent + f"  if ({size} >= 0) {{", indent + f"    {expr} = new {allocation};",
                indent + f"    for (int {idx} = 0; {idx} < {size}; {idx}++) {{"] + read_field(t[:-2], f"{expr}[{idx}]", indent + "      ", level + 1) + [indent + "    }", indent + "  }", indent + "}"]
    if t == "String": value = "readString(in)"
    elif t in primitive: value = f"in.read{primitive[t]}()"
    else: value = f"({java_type(t)}) read(in, depth + 1, budget)"
    return [indent + f"{expr} = {value};"]

lines = [header]
for name in concrete:
    lines.extend([f"      case TdApi.{name}.CONSTRUCTOR: {{", f"        TdApi.{name} v = (TdApi.{name}) value;"])
    for t, f in classes[name][1]: lines.extend(write_field(t, "v." + f, "        "))
    lines.extend(["        return;", "      }"])
lines.extend(['      default: throw new IOException("Unsupported article snapshot type: " + value.getConstructor());', "    }", "  }", "",
              "  private static TdApi.Object read (DataInputStream in, int depth, Budget budget) throws IOException {", "    budget.enter(depth);", "    int constructor = in.readInt();"])
lines.extend([
  "    if (budget.version != Version.CURRENT) {",
  "      // Both older schemas stored a single RichText. Count the new paragraph too.",
  "      switch (constructor) {"
])
for name, old_id in TEXT_QUOTES.items():
  block = classes[name][1][0][0].removesuffix("[]")
  lines.extend([
    f"        case {old_id}: {{",
    "          budget.enter(depth + 1);",
    "          TdApi.RichText text = (TdApi.RichText) read(in, depth + 2, budget);",
    "          TdApi.RichText credit = (TdApi.RichText) read(in, depth + 1, budget);",
    f"          return new TdApi.{name}(",
    f"            new TdApi.{block}[] {{new TdApi.{block}Paragraph(text)}}, credit);",
    "        }"
  ])
lines.extend([
  f"        case {TRANSFER_1826}:",
  "          // Legacy predates transfers; its allowlist below also rejects this alias.",
  "          constructor = TdApi.InternalLinkTypeTonWalletTransfer.CONSTRUCTOR;",
  "          break;",
  "        case TdApi.InputPageBlockExpandableBlockQuote.CONSTRUCTOR:",
  "        case TdApi.PageBlockExpandableBlockQuote.CONSTRUCTOR:",
  "        case TdApi.InternalLinkTypeTonWalletTransfer.CONSTRUCTOR:",
  "        case TdApi.InternalLinkTypeBotInvite.CONSTRUCTOR:",
  '          throw new IOException("Constructor does not belong to pre-1840 article schema");',
  "      }",
  "    }",
  "    if (budget.version == Version.LEGACY) {",
  "      // Only legacy snapshots may use the three historical tokenless constructors.",
  "      switch (constructor) {"
])
for name, (legacy_id, _) in TOKEN_CONSTRUCTORS.items():
  lines.extend([
    f"        case {legacy_id}:",
    f"          constructor = TdApi.{name}.CONSTRUCTOR;",
    "          break;"
  ])
for name in TOKEN_CONSTRUCTORS:
  lines.append(f"        case TdApi.{name}.CONSTRUCTOR:")
for name in sorted(ADDED_IN_1826):
  lines.append(f"        case TdApi.{name}.CONSTRUCTOR:")
lines.extend([
  '          throw new IOException("Constructor does not belong to legacy article schema");',
  "      }",
  "    }",
  "    switch (constructor) {",
  "      case 0: return null;"
])
for name in concrete:
    lines.extend([f"      case TdApi.{name}.CONSTRUCTOR: {{", f"        TdApi.{name} v = new TdApi.{name}();"])
    for t, f in classes[name][1]:
      if name in TOKEN_CONSTRUCTORS and f == "unpaidMessagesToken":
        lines.append('        v.unpaidMessagesToken = budget.version == Version.LEGACY ? "" : readString(in);')
      else:
        lines.extend(read_field(t, "v." + f, "        "))
    lines.extend(["        return v;", "      }"])
lines.extend(['      default: throw new IOException("Unsupported article snapshot constructor: " + constructor);', "    }", "  }", "",
              "  public interface Visitor { void accept (TdApi.Object value, int depth); }",
              "  public static void visit (TdApi.Object value, Visitor visitor) {",
              "    try { visit(value, visitor, 0, new Budget()); }",
              "    catch (IOException e) { throw new IllegalArgumentException(\"Invalid article tree\", e); }",
              "  }",
              "  private static void visit (TdApi.Object value, Visitor visitor, int depth, Budget budget) throws IOException {",
              "    budget.enter(depth);", "    if (value == null) return;", "    visitor.accept(value, depth);", "    switch (value.getConstructor()) {"])
def visit_field(t, expr, indent, level=0):
    base = t.replace("[]", "")
    if base in primitive or base == "String": return []
    if t.endswith("[]"):
        idx = "i" + str(level)
        return [indent + f"if ({expr} != null) {{", indent + f"  for (int {idx} = 0; {idx} < {expr}.length; {idx}++) {{"] + visit_field(t[:-2], f"{expr}[{idx}]", indent + "    ", level + 1) + [indent + "  }", indent + "}"]
    return [indent + f"visit({expr}, visitor, depth + 1, budget);"]
for name in concrete:
    lines.extend([f"      case TdApi.{name}.CONSTRUCTOR: {{", f"        TdApi.{name} v = (TdApi.{name}) value;"])
    for t, f in classes[name][1]: lines.extend(visit_field(t, "v." + f, "        "))
    lines.extend(["        return;", "      }"])
lines.extend(['      default: throw new IOException("Unsupported article tree constructor: " + value.getConstructor());', "    }", "  }", "",
              "  /** Rewrites rich-text fields in place, including nested captions, table cells and wrappers. */",
              "  public static void transformRichTexts (TdApi.Object tree, java.util.function.UnaryOperator<TdApi.RichText> transform) {",
              "    visit(tree, (value, depth) -> {", "      switch (value.getConstructor()) {"])
for name in concrete:
    fields = [(t, f) for t, f in classes[name][1] if t in ("RichText", "RichText[]")]
    if not fields:
        continue
    lines.extend([f"        case TdApi.{name}.CONSTRUCTOR: {{", f"          TdApi.{name} v = (TdApi.{name}) value;"])
    for t, f in fields:
        if t == "RichText[]":
            lines.extend([
              f"          if (v.{f} != null) {{",
              f"            for (int i = 0; i < v.{f}.length; i++) {{",
              f"              if (v.{f}[i] != null) {{",
              f"                v.{f}[i] = transform.apply(v.{f}[i]);",
              "              }",
              "            }",
              "          }"
            ])
        else:
            lines.extend([
              f"          if (v.{f} != null) {{",
              f"            v.{f} = transform.apply(v.{f});",
              "          }"
            ])
    lines.extend(["          break;", "        }"])
lines.extend(["      }", "    });", "  }", "}", ""])
generated = "\n".join(lines)
if args.check:
  if DEST.read_text(encoding="utf-8") != generated:
    raise SystemExit("ArticleCodec.java is stale; run scripts/generate-article-codec.py")
else:
  DEST.write_text(generated, encoding="utf-8", newline="\n")
print(f"{'Checked' if args.check else 'Generated'} {len(concrete)} typed constructors, "
      f"schema {CURRENT_SCHEMA}, TDLib source {source_commit}; reads 1826 {SCHEMA_1826} and legacy {LEGACY_SCHEMA}")
