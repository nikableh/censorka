"""Takes the store pictures in fastlane/metadata/android/en-US/images, always in the light theme:

    ./gradlew :androidApp:assembleDev
    python scripts/store_screenshots.py [picture ...]

A picture is named by its folder and file, as in phoneScreenshots/3_ruler. Without a name it takes them all. It needs
Pillow, and the emulator named in --avd.

It starts an emulator of its own on ports of its own, and nothing done there is kept, so it can run beside another one.
It opens docs/images/parcel.jpg, draws the redactions by touch and walks the app for each picture. A picture that shows
the same as the file in the repository leaves that file as it is.
"""

import argparse
import io
import os
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
IMAGES = ROOT / "fastlane" / "metadata" / "android" / "en-US" / "images"
PARCEL = ROOT / "docs" / "images" / "parcel.jpg"
APK = ROOT / "androidApp" / "build" / "outputs" / "apk" / "dev" / "androidApp-dev.apk"
APP = "moe.nikableh.censorka.dev"
MAIN = "moe.nikableh.censorka.MainActivity"
SDK = pathlib.Path(os.environ.get("ANDROID_HOME") or pathlib.Path.home() / "AppData/Local/Android/Sdk")

EMULATOR_PORT = 5610
ADB_PORT = 5139
WAIT_S = 60
PARCEL_WIDTH = 1500

NAME_PX = 104
LINE_PX = 70
LABEL_TILT = 7

# A Pixel 9. The overlays make room for its camera and corners, and a capture shows neither, so the frame draws them
PHONE = (1080, 2424, 420)
PHONE_OVERLAYS = ["com.android.internal.emulation.pixel_9", "com.android.systemui.emulation.pixel_9"]
CAMERA = (540, 71, 36)
CORNER = 132
# Android sets the clock 29 pixels nearer to its edge than the battery, which looks off beside a round corner
CLOCK = (0, 40, 150, 102)
CLOCK_SHIFT = 29
PHONE_PICTURE = (1530, 2720)
BACKGROUND = "#8F8CF7"

# Window size, density and what to show. A phone's picture is its screen in a frame, on 9:16. The others are the screen
# alone, in 16:9 for tablets and a foldable's own shapes
PICTURES = {
    "phoneScreenshots/1_editor": (*PHONE, "editor"),
    "phoneScreenshots/2_styles": (*PHONE, "styles"),
    "phoneScreenshots/3_ruler": (*PHONE, "ruler"),
    "phoneScreenshots/4_layers": (*PHONE, "layers"),
    "phoneScreenshots/5_text": (*PHONE, "text"),
    "phoneScreenshots/6_crop": (*PHONE, "crop"),
    "phoneScreenshots/7_export": (*PHONE, "export"),
    "phoneScreenshots/8_start": (*PHONE, "start"),
    "foldableScreenshots/1_editor": (2208, 1656, 420, "editor"),
    "foldableScreenshots/2_crop": (2160, 2160, 420, "crop"),
    "foldableScreenshots/3_editor": (1200, 1920, 420, "editor"),
    "foldableScreenshots/4_export": (2208, 1656, 300, "export"),
    "foldableScreenshots/5_editor": (2160, 2160, 420, "editor"),
    "tenInchScreenshots/1_editor": (2560, 1440, 320, "editor"),
    "tenInchScreenshots/2_styles": (2560, 1440, 320, "styles"),
    "tenInchScreenshots/3_crop": (2560, 1440, 320, "crop"),
    "tenInchScreenshots/4_export": (2560, 1440, 264, "export"),
}

# These differ on every run, so they do not count as a change
RANDOM_TEXT = re.compile(r"image-[0-9a-z]{4}\.\w+|Today, .+")
# The end of a stroke differs by some 30 pixels from run to run
NOISE_PIXELS = 100


class Device:
    def __init__(self, serial, adb_port):
        self.adb_command = [str(SDK / "platform-tools" / "adb"), "-P", str(adb_port), "-s", serial]
        self.read = None

    def adb(self, *arguments):
        return subprocess.run([*self.adb_command, *arguments], capture_output=True).stdout

    def shell(self, command):
        self.read = None
        return self.adb("shell", command).decode("utf-8", "replace")

    def nodes(self):
        """What is on screen as (label, bounds). A read takes 2 seconds, so it is kept until the next touch."""
        if self.read is None:
            self.read = self.read_screen()
        return self.read

    def read_screen(self):
        end = time.monotonic() + WAIT_S
        # It fails while something moves
        while time.monotonic() < end:
            xml = self.adb("exec-out", "uiautomator dump /dev/tty").decode("utf-8", "replace")
            if "</hierarchy>" in xml:
                tree = ElementTree.fromstring(xml[xml.index("<?xml") : xml.index("</hierarchy>") + 12])
                return [
                    (label.replace("\N{NO-BREAK SPACE}", " "), tuple(map(int, re.findall(r"-?\d+", node.get("bounds")))))
                    for node in tree.iter("node")
                    for label in {node.get("text"), node.get("content-desc")}
                    if label
                ]
        sys.exit("The screen could not be read")

    def matches(self, label, exact=False):
        return [b for text, b in self.nodes() if (text == label if exact else text.startswith(label))]

    def has(self, label):
        return bool(self.matches(label))

    def find(self, label, exact=False, last=False):
        end = time.monotonic() + WAIT_S
        while time.monotonic() < end:
            found = self.matches(label, exact)
            if found:
                return found[-1 if last else 0]
            self.read = None
        sys.exit(f"{label!r} is not on screen. There is {sorted({text for text, _ in self.nodes()})}")

    def tap_at(self, x, y):
        self.shell(f"input tap {x:.0f} {y:.0f}")

    def tap(self, label, exact=False, last=False):
        self.tap_at(*middle(self.find(label, exact, last)))

    def press(self, start, end):
        """Moves a finger from [start] to [end] and keeps it down. `input swipe` stops a little before its end."""
        steps = [[a + (b - a) * step / 8 for a, b in zip(start, end)] for step in range(9)]
        touches = ["DOWN", *["MOVE"] * 8]
        self.shell("; ".join(f"input motionevent {t} {x:.0f} {y:.0f}" for t, (x, y) in zip(touches, steps)))

    def lift(self, point):
        self.shell("input motionevent UP {:.0f} {:.0f}".format(*point))

    def drag(self, start, end):
        self.press(start, end)
        self.lift(end)
        self.still()

    def back(self):
        self.shell("input keyevent BACK")

    def answer(self, text, confirm="Set"):
        """Types into the dialog that is opening, over what its field holds, and confirms it."""
        self.find("Cancel", exact=True)
        self.shell(f"input keyevent MOVE_END; input keyevent {'DEL ' * 24}; input text '{text}'")
        self.tap(confirm, exact=True, last=True)

    def frame(self):
        return Image.open(io.BytesIO(self.adb("exec-out", "screencap", "-p"))).convert("RGB")

    def still(self):
        """The screen once two frames in a row are the same."""
        before = self.frame()
        for _ in range(40):
            now = self.frame()
            if now.tobytes() == before.tobytes():
                return now
            before = now
        sys.exit("The screen does not stop moving")

    def wait_until_calm(self):
        """Waits until the processors are mostly idle, which takes minutes after a boot."""

        def times():
            fields = list(map(int, self.shell("head -1 /proc/stat").split()[1:]))
            return fields[3], sum(fields)

        end = time.monotonic() + WAIT_S * 5
        while time.monotonic() < end:
            idle, total = times()
            time.sleep(4)
            idle_after, total_after = times()
            if (idle_after - idle) / (total_after - total) > 0.8:
                return

    def resize(self, width, height, density):
        overlay = "enable" if (width, height, density) == PHONE else "disable"
        overlays = "; ".join(f"cmd overlay {overlay} {name}" for name in PHONE_OVERLAYS)
        self.shell(f"{overlays}; wm size {width}x{height}; wm density {density}")
        self.density = density
        # The status bar is made again for the new size, without the demo values
        self.clean_status_bar()
        self.still()

    def clean_status_bar(self, clock="1000"):
        commands = [
            "exit",
            "enter",
            f"clock -e hhmm {clock}",
            "battery -e level 100 -e plugged false",
            "network -e wifi show -e level 4 -e fully true",
            "network -e mobile hide",
            "notifications -e visible false",
        ]
        self.shell("; ".join(f"am broadcast -a com.android.systemui.demo -e command {c}" for c in commands))


class Parcel:
    """The parcel on the canvas, addressed in its own pixels. It has to be at 100% and not turned."""

    def __init__(self, device):
        image = device.still()
        y = int(image.height * 0.42)
        canvas = image.getpixel((3, y))

        def differs(x, row):
            return sum(abs(a - b) for a, b in zip(image.getpixel((x, row)), canvas)) > 30

        self.left, right = longest_run([differs(x, y) for x in range(image.width)])
        self.top = y
        while differs(self.left + 4, self.top - 1):
            self.top -= 1
        self.scale = (right - self.left) / PARCEL_WIDTH

    def at(self, x, y):
        return self.left + x * self.scale, self.top + y * self.scale


def middle(bounds):
    return (bounds[0] + bounds[2]) / 2, (bounds[1] + bounds[3]) / 2


def longest_run(flags):
    """Start and end of the longest run of true values, over gaps of up to 3."""
    best, start, last = (0, 0), None, None
    for index, flag in enumerate([*flags, *[False] * 4]):
        if flag:
            start = index if start is None else start
            last = index
        elif start is not None and index - last > 3:
            best = max(best, (start, last + 1), key=lambda run: run[1] - run[0])
            start = None
    return best


class Walk:
    """The app from one picture to the next. Every scene starts and ends in the editor with the Name layer current."""

    def __init__(self, device, photo):
        self.device = device
        self.photo = photo

    # Drawing the drafts

    def open_photo(self):
        self.device.shell(
            f"am start -a android.intent.action.SEND -t image/jpeg --eu android.intent.extra.STREAM {self.photo} "
            f"-d {self.photo} --grant-read-uri-permission -n {APP}/{MAIN}"
        )
        self.device.find("Export", exact=True)

    def draw_second_draft(self):
        """A cropped one for the start screen, so its two rows differ, and a copy of it for Paste image."""
        self.open_photo()
        parcel = Parcel(self.device)
        self.brush(NAME_PX)
        self.stroke(parcel, (212, 987), (712, 924))
        self.device.tap("Crop and straighten")
        self.device.find("Straighten")
        x, top, _ = self.crop_handles()
        self.device.drag((x, top), (x, top + 700 * parcel.scale))
        self.device.tap("Apply")
        self.device.tap("Export", exact=True)
        self.device.tap("Copy to clipboard")
        self.device.tap("Back to editor")
        self.close_image()

    def draw_draft(self):
        self.open_photo()
        parcel = Parcel(self.device)
        self.brush(NAME_PX)
        self.stroke(parcel, (212, 987), (712, 924))
        self.new_layer()
        self.brush(LINE_PX)
        self.stroke(parcel, (230, 1078), (795, 1009))
        self.stroke(parcel, (240, 1157), (600, 1112))
        self.new_layer()
        self.stroke(parcel, (420, 1233), (632, 1207))
        self.device.tap("Select", exact=True)
        self.device.tap("Polygon")
        for corner in [(218, 1345), (1325, 1209), (1358, 1478), (252, 1614), (218, 1345)]:
            self.device.tap_at(*parcel.at(*corner))
            time.sleep(0.4)
        self.open_layers()
        for old, new in [("Region 1", "Barcode"), ("Stroke 3", "Phone"), ("Stroke 2", "Address"), ("Stroke 1", "Name")]:
            self.device.tap(f"More for {old}")
            self.device.tap("Rename", exact=True)
            self.device.answer(new, "Rename")
            self.device.find(f"More for {new}")
        self.pick_name_layer()

    def stroke(self, parcel, start, end):
        self.device.drag(parcel.at(*start), parcel.at(*end))

    def close_image(self):
        self.device.tap("Close image")
        self.device.find("Drafts", exact=True)

    # Tools and layers. A wide window shows the layers beside the image, a narrow one in a sheet

    def brush(self, size):
        if not self.device.has("Brush size, "):
            self.device.tap("Brush", exact=True)
        if self.device.has("Eraser size, "):
            self.device.tap("Eraser", exact=True)
        if self.device.has(f"Brush size, {size} "):
            return
        self.device.tap("Brush size, ")
        self.device.answer(size)
        self.device.find(f"Brush size, {size} ")

    def open_layers(self):
        if self.device.has("Layers, "):
            self.device.tap("Layers, ")
        self.device.find("New layer", exact=True)
        self.device.still()

    def close_layers(self):
        if self.device.has("Close sheet"):
            self.device.back()
            self.device.find("Layers, ")

    def new_layer(self):
        self.open_layers()
        self.device.tap("New layer", exact=True)
        self.device.tap("Empty layer")
        self.device.still()
        self.close_layers()

    def pick_name_layer(self):
        self.open_layers()
        self.device.tap("Name", exact=True)
        self.device.still()
        self.close_layers()

    def picture(self):
        """The screen, and the parts of it that differ on every run."""
        image = self.device.still()
        return image, [bounds for text, bounds in self.device.nodes() if RANDOM_TEXT.fullmatch(text)]

    # One method for each kind of picture

    def editor(self):
        self.brush(NAME_PX)
        return self.picture()

    def layers(self):
        self.brush(NAME_PX)
        self.open_layers()
        picture = self.picture()
        self.close_layers()
        return picture

    def styles(self):
        self.brush(NAME_PX)
        self.device.tap("Redaction style, ")
        self.device.find("Pixelate")
        picture = self.picture()
        self.device.back()
        return picture

    def ruler(self):
        self.open_layers()
        self.device.tap("Hide Barcode")
        self.close_layers()
        self.new_layer()
        self.brush(LINE_PX)
        parcel = Parcel(self.device)
        self.device.tap("Ruler", exact=True)
        self.device.tap("Ruler actions")
        self.device.tap("Type angle")
        self.device.answer(LABEL_TILT)
        self.device.still()
        # The grip is this far below the edge the stroke follows
        x, y = parcel.at(840, 1548)
        self.device.drag(middle(self.device.find("Move ruler")), (x, y + 39 * self.device.density / 160))
        start, end = parcel.at(551, 1545), parcel.at(910, 1502)
        self.device.press(start, end)
        picture = self.picture()
        self.device.lift(end)
        self.device.still()
        self.device.tap("Undo")
        self.device.tap("Ruler", exact=True)
        self.open_layers()
        self.device.tap("Show Barcode")
        self.device.still()
        self.close_layers()
        self.pick_name_layer()
        return picture

    def text(self):
        self.open_layers()
        self.device.tap("Barcode", exact=True)
        self.device.still()
        self.close_layers()
        parcel = Parcel(self.device)
        self.device.tap("Text", exact=True)
        self.device.find("Tap the image to add text")
        self.device.tap_at(*parcel.at(770, 1430))
        self.device.find("Words of the text")
        self.device.shell("input text 'Tracking%snumber%shidden'")
        self.device.tap("Done", exact=True)
        self.device.tap("Text settings")
        self.device.tap("Colour", exact=True)
        self.device.tap("White")
        self.device.back()
        # The settings zoom in on the text
        self.device.tap("Reset view")
        self.device.tap("Transform", exact=True)
        self.device.tap("Angle")
        x, y = middle(self.device.find("Turn left 0.1 degrees"))
        self.device.shell("; ".join([f"input tap {x:.0f} {y:.0f}"] * LABEL_TILT * 10))
        self.device.tap("Transform", exact=True, last=True)
        picture = self.picture()
        self.device.tap("Delete layer")
        self.device.still()
        self.pick_name_layer()
        return picture

    def crop(self):
        self.device.tap("Crop and straighten")
        self.straighten()
        # From the frame that fits the turned image to one just around the label
        x, top, bottom = self.crop_handles()
        scale = (bottom - top) / 1730
        self.device.drag((x, top), (x, top + 161 * scale))
        x, _, bottom = self.crop_handles()
        self.device.drag((x, bottom), (x, bottom - 101 * scale))
        picture = self.picture()
        self.device.tap("Cancel crop")
        self.device.find("Export", exact=True)
        return picture

    def straighten(self):
        left, top, right, bottom = self.device.find("Straighten")
        x, y = (left + right) / 2, (top + bottom) / 2
        degree = (right - left) / 90
        slop = 8 * self.device.density / 160
        for _ in range(9):
            off = LABEL_TILT - self.degrees()
            if abs(off) < 0.05:
                return
            self.device.drag((x, y), (x + off * degree + (slop if off > 0 else -slop), y))
        sys.exit(f"The crop did not reach {LABEL_TILT} degrees")

    def degrees(self):
        return float(next(m[1] for text, _ in self.device.nodes() if (m := re.fullmatch(r"(-?[\d.]+)°", text))))

    def crop_handles(self):
        """The middle of the frame, and its top and bottom handle, the outermost white bars there."""
        dial = self.device.find("Straighten")
        image = self.device.still()
        beside = dial[1] < image.height * 0.4 and dial[0] > image.width * 0.5
        x = (dial[0] - image.width // 50) // 2 if beside else image.width // 2
        rows = range(image.height // 10, image.height - 10 if beside else dial[1] - image.height * 6 // 100)
        white = [y for y in rows if all(min(image.getpixel((x + dx, y))) >= 254 for dx in range(-12, 13, 4))]
        return x, white[0] + 3, white[-1] - 3

    def export(self):
        self.device.tap("Export", exact=True)
        self.device.find("Save copy")
        if not self.device.has("Location"):
            self.device.tap("What is removed")
            self.device.find("Location")
        picture = self.picture()
        self.device.tap("Back to editor")
        self.device.find("Crop and straighten")
        return picture

    def start(self):
        self.close_image()
        newest = next(text for text, _ in self.device.nodes() if text.startswith("Today, "))
        hour, minute = map(int, re.search(r"(\d+):(\d+)", newest).groups())
        self.device.clean_status_bar(f"{hour:02}{minute:02}")
        image, random = self.picture()
        # The clock follows the drafts
        random.append((0, 0, image.width, self.device.find("Censorka", exact=True)[1]))
        self.device.clean_status_bar()
        self.device.tap(newest)
        self.device.find("Export", exact=True)
        self.pick_name_layer()
        return image, random


def in_phone(screen, random):
    """The screen in a phone, and [random] moved to where it is there."""
    times = 4
    left, top = ((whole - part) // 2 for whole, part in zip(PHONE_PICTURE, screen.size))

    def mask(*shapes):
        """Shapes as (bounds on the screen, corner radius), drawn larger and scaled down for smooth edges."""
        large = Image.new("L", [side * times for side in PHONE_PICTURE])
        for (x0, y0, x1, y1), radius in shapes:
            box = [(left + x0) * times, (top + y0) * times, (left + x1) * times - 1, (top + y1) * times - 1]
            ImageDraw.Draw(large).rounded_rectangle(box, radius * times, fill=255)
        return large.resize(PHONE_PICTURE, Image.Resampling.LANCZOS)

    def around(edge):
        return (-edge, -edge, screen.width + edge, screen.height + edge), CORNER + edge

    picture = Image.new("RGB", PHONE_PICTURE, BACKGROUND)
    shadow = ImageChops.offset(mask(around(20)), 0, 24).filter(ImageFilter.GaussianBlur(36))
    picture.paste("#3B3880", mask=shadow.point(lambda value: value * 45 // 100))
    right = screen.width + 28
    picture.paste("#3A3B40", mask=mask(((right, 560, right + 11, 700), 4), ((right, 780, right + 11, 1040), 4)))
    picture.paste("#55565C", mask=mask(around(32)))
    picture.paste("#0B0B0D", mask=mask(around(26)))
    screen = screen.copy()
    screen.paste(screen.crop(CLOCK), (CLOCK[0] + CLOCK_SHIFT, CLOCK[1]))
    framed = Image.new("RGB", PHONE_PICTURE)
    framed.paste(screen, (left, top))
    picture.paste(framed, mask=mask(around(0)))
    x, y, radius = CAMERA
    picture.paste("#000000", mask=mask(((x - radius, y - radius, x + radius, y + radius), radius)))
    return picture, [(x0 + left, y0 + top, x1 + left, y1 + top) for x0, y0, x1, y1 in random]


def save(name, image, random):
    """Writes the picture unless the file shows the same apart from [random]."""
    path = IMAGES / f"{name}.png"
    if path.exists():
        old, new = Image.open(path).convert("RGB"), image.copy()
        if old.size == new.size:
            for picture in (old, new):
                for bounds in random:
                    ImageDraw.Draw(picture).rectangle(bounds, fill=0)
            changed = ImageChops.difference(old, new).convert("L").point(lambda value: 255 if value > 8 else 0)
            if changed.histogram()[255] < NOISE_PIXELS:
                return "same"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)
    return "changed"


def start_emulator(avd):
    environment = {**os.environ, "ANDROID_ADB_SERVER_PORT": str(ADB_PORT)}
    command = [str(SDK / "emulator" / "emulator"), "-avd", avd, "-port", str(EMULATOR_PORT)]
    command += ["-read-only", "-no-snapshot", "-no-window", "-no-audio", "-no-boot-anim", "-gpu", "host"]
    process = subprocess.Popen(command, env=environment, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    device = Device(f"emulator-{EMULATOR_PORT}", ADB_PORT)
    end = time.monotonic() + 300
    while device.shell("getprop sys.boot_completed").strip() != "1":
        if process.poll() is not None or time.monotonic() > end:
            process.kill()
            sys.exit(f"The emulator {avd} did not start")
        time.sleep(2)
    return process, device


def prepare(device, apk):
    # The other apps on the emulator all start after the boot, and would slow the walk down
    device.shell(
        "cmd connectivity airplane-mode enable; settings put global hide_error_dialogs 1; "
        "pm disable-user --user 0 com.google.android.gms; cmd statusbar send-disable-flag notification-icons; "
        # A keyboard moves the dialogs, and the voice one takes the place of the other. Without one, typing arrives as keys
        "for keyboard in $(ime list -s | cut -d/ -f1); do pm disable-user --user 0 $keyboard; done; "
        "for app in $(pm list packages -3 | cut -d: -f2); do am force-stop $app; done; am kill-all"
    )
    device.wait_until_calm()
    device.shell(
        "settings put global sysui_demo_allowed 1; settings put secure navigation_mode 2; cmd uimode night no; "
        "settings put global window_animation_scale 0; settings put global transition_animation_scale 0"
    )
    # The first demo after a boot shows the Wi-Fi icon twice
    device.clean_status_bar()
    # Neither installs nor shared storage work right after the boot counts as complete
    end = time.monotonic() + WAIT_S * 2
    install = [*device.adb_command, "install", "-r", "--streaming", str(apk)]
    while (installed := subprocess.run(install, capture_output=True)).returncode != 0 and time.monotonic() < end:
        time.sleep(2)
    if installed.returncode != 0:
        sys.exit(f"The app did not install:\n{installed.stdout.decode()}{installed.stderr.decode()}")
    device.shell(f"pm clear {APP}; cmd locale set-app-locales {APP} --locales en")
    photo = "/storage/emulated/0/Pictures/parcel.jpg"
    while time.monotonic() < end:
        device.adb("push", str(PARCEL), photo)
        device.shell(f"content call --uri content://media/ --method scan_file --arg {photo}")
        rows = device.shell("content query --uri content://media/external/images/media --projection _id:_display_name")
        if found := re.search(r"_id=(\d+), _display_name=parcel\.jpg", rows):
            return f"content://media/external/images/media/{found[1]}"
        time.sleep(1)
    sys.exit("The parcel did not reach the gallery")


def take(device, apk, names):
    photo = prepare(device, apk)
    device.resize(*PHONE)
    walk = Walk(device, photo)
    if "phoneScreenshots/8_start" in names:
        walk.draw_second_draft()
    walk.draw_draft()
    window = PHONE
    for name in names:
        *size, scene = PICTURES[name]
        if tuple(size) != window:
            device.resize(*size)
            window = tuple(size)
        picture = getattr(walk, scene)()
        if window == PHONE:
            picture = in_phone(*picture)
        print(f"{name}: {save(name, *picture)}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("picture", nargs="*", choices=[[], *PICTURES], metavar="picture")
    parser.add_argument("--avd", default="Medium_Phone_API_37.0")
    parser.add_argument("--apk", type=pathlib.Path, default=APK)
    options = parser.parse_args()
    if not options.apk.exists():
        sys.exit(f"{options.apk} is missing. Run ./gradlew :androidApp:assembleDev")

    process, device = start_emulator(options.avd)
    try:
        take(device, options.apk, options.picture or list(PICTURES))
    finally:
        device.adb("emu", "kill")
        process.wait(60)
        subprocess.run([device.adb_command[0], "-P", str(ADB_PORT), "kill-server"], capture_output=True)


if __name__ == "__main__":
    main()
