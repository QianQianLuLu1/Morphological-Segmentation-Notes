"""Run one real single and one real five-card draw on a dedicated Android test device.
Usage: python tools/record_frames.py --serial emulator-5582 --out build/perf/round1 [--debug]
Begin on the selected app's portrait home screen with no open pack. This script
adds six draws to that test profile. No app data is cleared or settings changed.
Use --album-swipe X FROM_Y TO_Y on the open gallery for a scroll-only trace.
"""
import argparse
from contextlib import contextmanager
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.chaiciji.app"
TRACE_CONFIG = """buffers { size_kb: 32768 fill_policy: RING_BUFFER }
duration_ms: 19000
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
data_sources { config { name: "linux.process_stats" process_stats_config { scan_all_processes_on_start: true } } }
""".replace("\n", " ")


class Device:
    def __init__(self, serial, package=PACKAGE):
        self.adb = ["adb", "-s", serial]
        self.package = package

    def call(self, *args):
        return subprocess.check_output(self.adb + list(map(str, args)), timeout=12).decode("utf-8").strip()

    def labels(self):
        raw = self.call("exec-out", "uiautomator", "dump", "/dev/tty")
        root = ET.fromstring(raw[raw.index("<?xml"):raw.index("</hierarchy>")+12])
        result = {}
        for node in root.iter("node"):
            if node.get("package") != self.package:
                continue
            title = node.get("text") or node.get("content-desc")
            if title:
                result[title] = tuple(map(int, re.findall(r"\d+", node.get("bounds"))))
        return result

    def stamp(self):
        return float(self.call("shell", "cat", "/proc/uptime").split()[0])

    def tap(self, xy):
        self.call("shell", "input", "tap", *xy)

    def check_card(self, num, label):
        labels=self.labels()
        if label not in labels or not any(f"{num} / 5" in k for k in labels):
            raise RuntimeError("Unexpected reveal state. Discard this trace.")
        return labels


def center(rect):
    l,t,r,b=rect
    return ((l+r)//2,(t+b)//2)


@contextmanager
def capture(d, trace, duration=19000):
    with trace.open("xb") as output:
        config=TRACE_CONFIG.replace('duration_ms: 19000',f'duration_ms: {duration}')
        cmd="echo '"+config+"' | perfetto --txt -c - -o - 2>/dev/null"
        proc=subprocess.Popen(d.adb+["exec-out",cmd], stdout=output)
        try:
            time.sleep(.8)
            yield
            if proc.wait(timeout=12)!=0:
                raise RuntimeError("Perfetto failed.")
        finally:
            if proc.poll() is None:
                proc.terminate()
                proc.wait(timeout=8)


def record(serial, out, debug=False, album_swipe=None):
    out.parent.mkdir(parents=True, exist_ok=True)
    trace, meta = out.with_suffix(".trace"), out.with_suffix(".json")
    if trace.exists() or meta.exists():
        raise FileExistsError("Use a different trace name for each measurement.")
    d = Device(serial, PACKAGE + (".debug" if debug else ""))
    home = d.labels()
    if album_swipe:
        if "收藏图鉴" not in home or not any(k.startswith("#") for k in home):
            raise RuntimeError("Open the gallery with enough results to scroll.")
        x,y1,y2=album_swipe
        marks={"scenario":"album","swipe":album_swipe}
        if debug:
            marks["variant"]="debug"
        with capture(d,trace,9000):
            for i in range(1,4):
                # Exclude finger-down latency and lift. Keep the middle second.
                marks[f"scroll{i}"]=round(d.stamp()+.3,3)
                d.call("shell","input","swipe",x,y1,x,y2,1600)
                time.sleep(.48)
        after=d.labels()
        if ("收藏图鉴" not in after or trace.stat().st_size<10000 or
                {k for k in after if k.startswith("#")}=={k for k in home if k.startswith("#")}):
            raise RuntimeError("Gallery did not scroll. Discard this trace.")
        meta.write_text(json.dumps(marks,indent=2)+"\n",encoding="ascii")
        return
    if not {"拆词记", "单抽", "五连抽", "抽卡记录"}.issubset(home):
        raise RuntimeError("Open " + d.package + " on its home screen and finish any open pack.")
    d.tap(center(home["单抽"]))
    time.sleep(.75)
    sealed=d.labels()
    rect=next((v for k,v in sealed.items() if k.startswith("按住卡包顶部")),None)
    if not rect or "沿虚线向右撕开" not in sealed:
        raise RuntimeError("Cannot identify the sealed pack.")
    l,t,r,b=rect
    w,h=r-l,b-t
    density=(sealed["返回"][2]-sealed["返回"][0])/42
    if center(sealed["沿虚线向右撕开"])[1] < b:
        raise RuntimeError("Use portrait orientation.")
    # Same local stage dimensions as PackStage. Aim at the yellow tab and
    # finish just beyond the far edge to allow for the idle tilt.
    scale=min(w*.685/300,h*.815/408,1.3*density)
    x=l+w*.5
    y=t+h*.494-155*scale
    path=(round(x-146*scale),round(y+12*scale),min(r-1,round(x+163*scale)),round(y-10*scale))
    next_card=(round(x),round(b+64*density))
    marks={}
    def mark(name):
        marks[name]=d.stamp()
        print(name,marks[name],flush=True)
    with capture(d,trace):
        mark("tear1")
        d.call("shell","input","swipe",*path,740)
        time.sleep(2)
        d.tap(next_card)
        time.sleep(.85)
        d.tap(center(home["五连抽"]))
        time.sleep(.8)
        mark("tear5")
        d.call("shell","input","swipe",*path,810)
        time.sleep(2)
        for n in range(2,6):
            mark("flip"+str(n))
            d.tap(next_card)
            time.sleep(1.78)
    labels=d.check_card(5,"本包一览")
    d.tap(center(labels["本包一览"]))
    time.sleep(.6)
    summary=d.labels()
    if "返回抽卡" not in summary:
        raise RuntimeError("Missing pack summary.")
    l,t,r,b=summary["返回抽卡"]
    # Some API 31 UIAutomator builds clip the dump to the usable height from y=0.
    # A large status-bar inset can leave the visible footer with empty bounds.
    if r>l and b>t:
        d.tap(center((l,t,r,b)))
    elif "本包一览" in summary:
        d.call("shell","input","keyevent","BACK")
    else:
        raise RuntimeError("Cannot locate the summary action.")
    time.sleep(.5)
    if "五连抽" not in d.labels() or trace.stat().st_size<10000:
        raise RuntimeError("No usable trace.")
    if debug:
        marks["variant"]="debug"
    meta.write_text(json.dumps(marks,indent=2)+"\n",encoding="ascii")


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial",required=True)
    parser.add_argument("--out",type=Path,required=True)
    parser.add_argument("--debug",action="store_true",help="Measure the separate .debug installation")
    parser.add_argument("--album-swipe",type=int,nargs=3,metavar=("X","FROM_Y","TO_Y"),
                        help="Measure three 1.6 second vertical swipes in the open gallery, in pixels")
    options=parser.parse_args()
    record(options.serial,options.out,options.debug,options.album_swipe)
