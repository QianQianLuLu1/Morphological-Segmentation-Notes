"""Measure discrete transitions in a disposable debug profile, using only local adb.

Start at the portrait home screen in 入门, with at least two new words.
This clears gallery filters and grades one word as 记住了. It never clears app data.
"""
import argparse
import json
import re
import time
from pathlib import Path

from record_frames import Device, PACKAGE, capture, center


def remaining(labels):
    return next((int(m[1]) for label in labels
                 if (m := re.fullmatch(r"本轮剩余 (\d+) 词", label))), 0)


def record(serial, out):
    out.parent.mkdir(parents=True, exist_ok=True)
    trace, meta = out.with_suffix(".trace"), out.with_suffix(".json")
    if trace.exists() or meta.exists():
        raise FileExistsError("Use a new output prefix for each run.")
    device = Device(serial, PACKAGE + ".debug")
    home = device.labels()
    if not {"入门", "单抽", "五连抽", "图鉴", "我的"}.issubset(home):
        raise RuntimeError("Open the debug home screen in 入门 and finish active packs.")

    def tap(labels, name, delay=.48):
        box = labels[name]
        if box[2] <= box[0] or box[3] <= box[1]:
            raise ValueError("Unreachable control " + name)
        device.tap(center(box))
        time.sleep(delay)

    # Find the controls outside the measured intervals. No hierarchy dump during capture.
    tap(home, "学习")
    study = device.labels()
    tap(study, "学习新词")
    review = device.labels()
    before = remaining(review)
    if before < 2 or "记住了" not in review:
        raise RuntimeError("Collect at least two new 入门 words first.")
    tap(review, "返回")
    tap(home, "图鉴")
    gallery = device.labels()
    tap(gallery, "清除筛选")
    gallery = device.labels()
    card = next(name for name in gallery if "CET-" in name and "已获得 ×" in name)
    tap(gallery, card)
    detail = device.labels()
    if "单词详情" not in detail:
        raise RuntimeError("Expected the detail screen.")
    tap(detail, "返回")

    marks = {"scenario": "interactions", "variant": "debug", "windows": {}}

    def measure(name, steps):
        marks[name] = device.stamp()
        for labels, button in steps:
            tap(labels, button, .085)
        # End after the last transition has had time to settle. The analyzer uses only
        # the intervals between presented app frames, never the wait after the final frame.
        time.sleep(.43)
        marks["windows"][name] = round(device.stamp() - marks[name], 3)
        time.sleep(.22)

    with capture(device, trace, 10000):
        measure("open", [(gallery, card)])
        measure("return", [(detail, "返回")])
        measure("filters", [(gallery, f) for f in ["六级", "四级", "全部"]])
        measure("tabs", [(home, t) for t in ["学习", "我的", "图鉴", "学习"]])
        measure("study", [(study, "学习新词")])
        measure("grade", [(review, "记住了")])
    after = device.labels()
    if remaining(after) != before-1 or "记住了" not in after or trace.stat().st_size < 10000:
        raise RuntimeError("Unexpected final state. Discard this trace.")
    meta.write_text(json.dumps(marks, indent=2)+"\n", encoding="ascii")
    tap(after, "返回")
    tap(home, "抽卡")
    print(out.name, "OK", before, "->", before-1)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    record(args.serial, args.out)
