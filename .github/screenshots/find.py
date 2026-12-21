import sys, re, xml.etree.ElementTree as ET
# Sucht in einem uiautomator-Dump ein Element (content-desc, Text oder Klasse) und gibt die Mitte aus
path, needle = sys.argv[1], sys.argv[2]
for n in ET.parse(path).iter("node"):
    a = n.attrib
    if needle in (a.get("content-desc"), a.get("text")) or (needle.startswith("class:") and needle[6:] in a.get("class", "")):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", a["bounds"]))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
