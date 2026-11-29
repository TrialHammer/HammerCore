#!/usr/bin/env python3
"""Relocate triumph-gui classes (dev/triumphteam/gui) to Nexo's relocated
package (com/nexomc/libs/gui). Both package strings are 19 bytes, so a raw
constant-pool replacement keeps every descriptor valid. This produces a
compile-only API jar matching the classes Nexo ships at runtime."""
import os, sys, zipfile

src_jar, out_jar = sys.argv[1], sys.argv[2]
OLD_SLASH, NEW_SLASH = b"dev/triumphteam/gui", b"com/nexomc/libs/gui"
OLD_DOT, NEW_DOT = b"dev.triumphteam.gui", b"com.nexomc.libs.gui"
assert len(OLD_SLASH) == len(NEW_SLASH) and len(OLD_DOT) == len(NEW_DOT)

with zipfile.ZipFile(src_jar) as zin, zipfile.ZipFile(out_jar, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        name = item.filename
        if name.startswith("dev/triumphteam/gui/"):
            data = data.replace(OLD_SLASH, NEW_SLASH).replace(OLD_DOT, NEW_DOT)
            name = name.replace("dev/triumphteam/gui/", "com/nexomc/libs/gui/")
            zout.writestr(name, data)
print("relocated", src_jar, "->", out_jar)
