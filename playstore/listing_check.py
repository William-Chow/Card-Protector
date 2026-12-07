"""Count the store listing fields in listing.md against Play's limits."""
import re, sys
text = open(sys.argv[1] if len(sys.argv) > 1 else "listing.md", encoding="utf-8").read().split("\n# Release notes")[0]
for section in re.split(r"^## ", text, flags=re.M)[1:]:
    name = section.splitlines()[0]
    short = re.search(r"^Short:\n(.+)$", section, re.M)
    full = re.search(r"^Full:\n(.+)", section, re.S | re.M)
    if not short:
        continue
    s, f = short.group(1).strip(), full.group(1).strip()
    print(f"{name:32} short {len(s):3}/80  full {len(f):4}/4000", "!!" if len(s) > 80 or len(f) > 4000 else "")
