# PlatformIO pre-script for the Raspberry Pi Pico 2 W: QRCode 0.0.1 is intentionally pinned, but its C header predates
# C23 and redeclares bool, true and false. They became language keywords in C23, which the pinned Pico toolchain uses.
# Keep C23 for the firmware and patch only the installed, version-checked dependency before it is compiled.
import os
Import("env")

# C++ files retain their framework-selected standard; only C files must explicitly use the C23 keywords below.
env.Append(CFLAGS=["-std=gnu23"])

lib = os.path.join(env.subst("$PROJECT_LIBDEPS_DIR"), env.subst("$PIOENV"), "QRCode", "src", "qrcode.h")
legacy = """#ifndef __cplusplus
typedef unsigned char bool;
static const bool false = 0;
static const bool true = 1;
#endif"""
compatible = """#if !defined(__cplusplus) && (!defined(__STDC_VERSION__) || __STDC_VERSION__ < 202311L)
typedef unsigned char bool;
static const bool false = 0;
static const bool true = 1;
#endif  // C23 provides bool, false and true as keywords"""

with open(lib, encoding="utf-8") as f:
    text = f.read()
if compatible in text:
    pass
elif legacy in text:
    with open(lib, "w", encoding="utf-8") as f:
        f.write(text.replace(legacy, compatible, 1))
else:
    raise RuntimeError("qrcode_c23.py: unexpected QRCode 0.0.1 header")
