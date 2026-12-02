#!/usr/bin/env python3
"""把 Rime pinyin_simp 词库转成输入法用的紧凑格式：
输出「拼音<TAB>词<TAB>权重」，一行一条。

用法：
    python3 prepare_dict.py [源文件 ...]
不传参数时，按顺序合并下列文件中存在的项并去重：
    /tmp/pinyin_full.yaml
    /tmp/rime_parts/part1
    /tmp/pinyin_test.txt
"""
import os
import sys

DEFAULT_SOURCES = [
    "/tmp/pinyin_full.yaml",
    "/tmp/rime_parts/part1",
    "/tmp/pinyin_test.txt",
]
sources = sys.argv[1:] if len(sys.argv) > 1 else DEFAULT_SOURCES
dst = "/Users/gao/my/project/shurufa/assets/pinyin.txt"

entries = {}
for path in sources:
    if not os.path.exists(path):
        continue
    with open(path, encoding="utf-8", errors="ignore") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#") or line in ("---", "..."):
                continue
            if line.startswith(("name:", "version:", "sort:")):
                continue
            parts = line.split("\t")
            if len(parts) < 3:
                continue
            word = parts[0].strip()
            # Rime 词组的拼音用空格分隔音节（如 "fei ren"），用户输入时不带空格
            pinyin = parts[1].strip().replace(" ", "")
            # 去掉声调数字（保险起见）
            pinyin = "".join(ch for ch in pinyin if not ch.isdigit())
            if not word or not pinyin:
                continue
            try:
                weight = int(parts[2].strip())
            except ValueError:
                weight = 0
            key = (pinyin, word)
            if key not in entries or weight > entries[key]:
                entries[key] = weight

rows = sorted(entries.items(), key=lambda kv: (kv[0][0], -kv[1], kv[0][1]))
with open(dst, "w", encoding="utf-8") as f:
    for (pinyin, word), weight in rows:
        f.write(f"{pinyin}\t{word}\t{weight}\n")

print(f"合并词条 {len(rows)}，输出：{dst}，大小：{os.path.getsize(dst)} 字节")
