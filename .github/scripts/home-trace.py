#!/usr/bin/env python3
"""What a cold Home's threads did, from an atrace text: `home-trace.py trace.txt pid`.

Adds up each slice's own time (its children's taken off) by name, per thread, for the app's
process, and lists the longest frames on the RenderThread with what they held. Names keep no
numbers, so "Compiling 0x1f..." and the like add up.
"""
import collections
import re
import sys

LINE = re.compile(r"^\s*(.+?)-(\d+)\s+(?:\(\s*[\d-]+\)\s+)?\[\d+\]\s+\S+\s+([\d.]+): (?:tracing_mark_write|0x\w+|print): ([BE])(?:\|(\d+)(?:\|(.*))?)?\s*$")


def main(path, pid):
    stacks = collections.defaultdict(list)
    own = collections.Counter()
    count = collections.Counter()
    longest = []
    first = None
    for line in open(path, errors="replace"):
        m = LINE.match(line)
        if not m:
            continue
        thread, tid, at, kind, of, name = m.group(1), m.group(2), float(m.group(3)), m.group(4), m.group(5), m.group(6)
        stack = stacks[tid]
        if kind == "B":
            # (another process' slice still opens one on its own thread; the pid filters the sums)
            name = re.sub(r"0x[0-9a-f]+|\d+", "N", name or "?")[:90]
            stack.append([name, at, 0.0, of, collections.Counter()])
            continue
        if not stack:
            continue
        name, start, inside, of, held = stack.pop()
        took = at - start
        if stack:
            stack[-1][2] += took
            stack[-1][4].update(held)
            stack[-1][4][name] += took - inside
        if of != pid:
            continue
        first = start if first is None else min(first, start)
        own[(thread, name)] += took - inside
        count[(thread, name)] += 1
        if not stack and took > 0.1:
            longest.append((took, start, thread, name, held))
    print("own ms   times  thread: slice")
    for (thread, name), s in own.most_common(45):
        print("%7.0f %6d  %s: %s" % (s * 1000, count[(thread, name)], thread, name))
    print("\nthe longest outermost slices (over 100 ms), and what they held")
    for took, start, thread, name, held in sorted(longest, key=lambda x: -x[0])[:12]:
        print("%7.0f ms at +%.1f s  %s: %s" % (took * 1000, start - first, thread, name))
        for n, s in held.most_common(4):
            print("            %6.0f ms  %s" % (s * 1000, n))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
