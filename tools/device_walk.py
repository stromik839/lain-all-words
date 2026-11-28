#!/usr/bin/env python3
"""
Walks through the app on an emulator: the first start, the list of episodes, the test episode,
the video, choosing who speaks, and the corrected text written to the output folder.

After every step the words on the screen are printed and a screenshot is kept.
A step that cannot be done fails the check. Usage: device_walk.py <api>
"""
import html
import os
import re
import subprocess
import sys
import time

PKG = "app.lainwords"
API = sys.argv[1] if len(sys.argv) > 1 else "?"
OUT = f"device-report/api-{API}"
os.makedirs(OUT, exist_ok=True)
problems = []
shot_n = 0


def adb(*args, timeout=60):
    try:
        return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        return ""


CRASH_LINES = r"Fatal signal|SIGSEGV|SIGABRT|SIGBUS|Abort message|backtrace:|#0[0-9] pc|FATAL EXCEPTION|AndroidRuntime|UnsatisfiedLink|dlopen|has died|Killing .*lainwords|lowmemorykiller|am_kill|am_crash|am_anr"
died_reported = False


def report_death(step):
    """The app is gone: what the system log says about it, right in the build log."""
    global died_reported
    if died_reported:
        return
    died_reported = True
    print(f"::error::Android API {API}: the app is gone at step {step}; the system log says:")
    log = adb("logcat", "-d", "-v", "threadtime", timeout=120)
    lines = [l for l in log.splitlines() if re.search(CRASH_LINES, l)]
    for l in lines[-70:]:
        print("    " + l[:260])


def dump():
    nodes = raw_dump()
    for _ in range(6):
        # a system window "… isn't responding" of another app (the emulator's launcher at a cold boot)
        anr = next((n for n in nodes if re.search(r"(isn.t responding|не отвечает)$", n["text"])), None)
        if not anr:
            return nodes
        button = next((n for n in nodes if n["text"] in ("Wait", "Close app", "Подождать", "Закрыть приложение")), None)
        if "Слова" in anr["text"] or "Lain" in anr["text"]:
            print(f"::warning::Android API {API}: «{anr['text']}» — the app itself was not responding")
            button = next((n for n in nodes if n["text"] in ("Wait", "Подождать")), button)
        else:
            print(f"  (system window «{anr['text']}» closed)")
            button = next((n for n in nodes if n["text"] in ("Close app", "Закрыть приложение")), button)
        if button:
            tap(button)
        else:
            adb("shell", "input", "keyevent", "4")
        time.sleep(3)
        nodes = raw_dump()
    return nodes


def raw_dump():
    for _ in range(4):
        adb("shell", "rm", "-f", "/sdcard/ui.xml")
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", timeout=30)
        xml = adb("shell", "cat", "/sdcard/ui.xml")
        if "<hierarchy" in xml:
            nodes = []
            for m in re.finditer(r"<node ([^>]*?)/?>", xml):
                a = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
                b = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", a.get("bounds", ""))
                if not b:
                    continue
                x1, y1, x2, y2 = map(int, b.groups())
                if x2 <= x1 or y2 <= y1:
                    continue
                nodes.append({
                    "text": html.unescape(a.get("text", "")).strip(),
                    "desc": html.unescape(a.get("content-desc", "")).strip(),
                    "box": (x1, y1, x2, y2),
                })
            return nodes
        time.sleep(2)
    return []


def words(nodes):
    seen = []
    for n in nodes:
        for v in (n["text"], n["desc"]):
            if v and v not in seen:
                seen.append(v)
    return " | ".join(seen)[:1500] or "(nothing readable)"


def shot(name):
    global shot_n
    shot_n += 1
    path = f"{OUT}/{shot_n:02d}-{name}.png"
    with open(path, "wb") as f:
        try:
            f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=30).stdout)
        except subprocess.TimeoutExpired:
            pass


def show(step):
    nodes = dump()
    print(f"[{step}] {words(nodes)}")
    shot(step)
    if not alive():
        report_death(step)
    return nodes


def find(nodes, pattern, last=False):
    rx = re.compile(pattern)
    found = [n for n in nodes if rx.search(n["text"]) or rx.search(n["desc"])]
    if not found:
        return None
    return found[-1] if last else found[0]


def tap(n):
    x1, y1, x2, y2 = n["box"]
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


def alive():
    return adb("shell", "pidof", PKG).strip() != ""


size = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size"))
W, H = (int(size.group(1)), int(size.group(2))) if size else (1080, 2400)


def scroll_down():
    adb("shell", "input", "swipe", str(W // 2), str(H * 3 // 4), str(W // 2), str(H // 4), "400")
    time.sleep(1.2)


def tap_text(pattern, step, scroll=3, wait=2.0, required=True, last=False):
    """Taps the element whose words match (the last one with [last]); scrolls down to find it."""
    for _ in range(scroll + 1):
        nodes = dump()
        n = find(nodes, pattern, last)
        if n:
            tap(n)
            time.sleep(wait)
            return show(step)
        scroll_down()
    msg = f"«{pattern}» not found for step {step}"
    if required:
        problems.append(msg)
        print(f"::error::Android API {API}: {msg}")
    else:
        print(f"  ({msg})")
    return show(step + "-missing")




def main():
    adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    time.sleep(6)
    nodes = show("first-start")
    if not find(nodes, "Подготовка к работе|Слова Лэйн"):
        problems.append("the first screen did not show")

    # Android 10 and older: the permission is asked for by the app (granted by install -g already)
    tap_text(r"^Найти сам$", "find-folders", wait=6)
    nodes = show("folders-found")
    if not find(nodes, r"/Lain"):
        problems.append("the test folder was not found by «Найти сам»")
    tap_text(r"^Готово — к сериям$", "to-episodes", scroll=4, wait=5)

    nodes = show("episodes")
    tap_text(r"ТЕСТ|Серия 01|Уровень 01", "episode-dialog", wait=3)
    tap_text(r"^(Начать|Продолжить)$", "review-open", wait=10)

    nodes = show("review")
    if not find(nodes, "Кто говорит"):
        problems.append("the review screen did not open")
    if find(nodes, "не запустился|не открылось|не смог"):
        problems.append("the video did not open: " + words(nodes)[:300])

    # play the current line and look at the picture
    n = find(nodes, r"^Играть$")
    if n:
        tap(n)
        time.sleep(7)
        nodes = show("playing")
        if find(nodes, "Картинка не выводится"):
            print(f"::warning::Android API {API}: the video played without a picture on this emulator")
    else:
        problems.append("no play button")

    # the first line (a sign): confirmed as it is
    tap_text(r"^✓ Верно, дальше$", "confirm", wait=4)
    # the next lines: Lain says them
    for i in range(3):
        # the group's title says "Лэйн" too: the button is the last one
        tap_text(r"^Лэйн$", f"pick-lain-{i + 1}", wait=4, last=True)
    nodes = show("after-picks")
    m = re.search(r"Проверено (\d+) из (\d+)", words(nodes))
    if not m or int(m.group(1)) < 2:
        problems.append("lines were not marked as reviewed: " + (m.group(0) if m else "no counter"))

    tap_text(r"^Все реплики$", "all-lines", wait=3)
    tap_text(r"^Кто говорит$", "cast-again", wait=2, required=False)

    # leaving the episode writes the corrected text
    adb("shell", "input", "keyevent", "4")
    time.sleep(4)
    show("back-to-episodes")
    text = adb("shell", "cat", "/sdcard/Lain/repliki_lain/SEL_01.txt")
    print("--- corrected text written by the app ---")
    print(text.strip()[:1500] or "(none)")
    if "Лэйн:" not in text:
        problems.append("the corrected text with «Лэйн:» was not written to /sdcard/Lain/repliki_lain/SEL_01.txt")
    progress = adb("shell", "ls", "/sdcard/Lain/repliki_lain/progress")
    if "SEL_01.json" not in progress:
        problems.append("the progress file was not written")

    # the settings screen opens
    nodes = dump()
    n = find(nodes, r"^Настройки$")
    if n:
        tap(n)
        time.sleep(3)
        show("settings")
        scroll_down()
        scroll_down()
        show("settings-2")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)

    if not alive():
        problems.append("the app is not running at the end")

    if problems:
        for p in problems:
            print(f"::error::Android API {API}: {p}")
        return 1
    print(f"Android API {API}: the walk went through")
    return 0


sys.exit(main())
