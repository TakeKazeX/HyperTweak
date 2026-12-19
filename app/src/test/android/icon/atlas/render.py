#!/usr/bin/env python3
"""Draw the debug APK on a detached Android Canvas and compare its signal masks."""
import argparse
import filecmp
import os
from pathlib import Path
import subprocess
import tempfile
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--baseline-apk", type=Path)
    parser.add_argument("--golden", type=Path, help="Previously accepted atlas on the same device and font")
    args = parser.parse_args()
    src = Path(__file__).resolve().parent
    app = src.parents[4]
    sdk = Path(os.getenv("ANDROID_HOME", Path.home() / "Library/Android/sdk"))
    android = sorted((sdk / "platforms").glob("android-37*/android.jar"))[-1]
    classes = app / "build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"
    remote = "/data/local/tmp/ht-icons-" + uuid.uuid4().hex
    args.output.parent.mkdir(parents=True, exist_ok=True)

    def adb(*params):
        subprocess.run(["adb", *params], check=True)

    def render(name, apk, dest):
        adb("push", apk, remote + "/module.apk")
        adb("shell", "CLASSPATH=" + remote + "/classes.dex:" + remote + "/module.apk",
            "app_process", "/", name, *([remote + "/module.apk"] if name == "IconAtlas" else []),
            remote + "/result")
        adb("pull", remote + "/result", dest)

    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        subprocess.run(["javac", "--release", "17", "-cp", os.pathsep.join(map(str, [android, classes])),
                        "-d", work, src.parents[1] / "duo/ProbeResources.java", *src.glob("*.java")], check=True)
        subprocess.run([sdk / "build-tools/37.0.0/d8", "--min-api", "36", "--lib", android,
                        "--output", work, *work.glob("*.class")], check=True)
        adb("shell", "mkdir", remote)
        try:
            adb("push", work / "classes.dex", remote + "/classes.dex")
            render("IconAtlas", args.apk, work / "atlas.png")
            if args.golden and not filecmp.cmp(args.golden, work / "atlas.png", shallow=False):
                (args.output.parent / "actual-atlas.png").write_bytes((work / "atlas.png").read_bytes())
                raise SystemExit("Atlas changed. Inspect actual-atlas.png")
            args.output.write_bytes((work / "atlas.png").read_bytes())
            if args.baseline_apk:
                render("SignalPixels", args.baseline_apk, work / "before")
                render("SignalPixels", args.apk, work / "after")
                if not filecmp.cmp(work / "before", work / "after", shallow=False):
                    raise SystemExit("Signal mask geometry or alpha changed")
                print("PASS signal pixel parity")
        finally:
            adb("shell", "rm", "-rf", remote)


if __name__ == "__main__":
    main()
