# -*- coding: utf-8 -*-
"""Replace legacy character illustrations with the new white-blue brand art.

Every target keeps its original pixel size, aspect and alpha mode, so app
layouts are unaffected; only the picture content changes.
"""
import os
from PIL import Image

BASE = os.path.dirname(os.path.abspath(__file__))
WEB = r"D:\01项目\shiti-quiz\apps\web\media"
AND = r"D:\01项目\shiti-quiz\apps\android\app\src\native\res\drawable-nodpi"
AND_MAIN = r"D:\01项目\shiti-quiz\apps\android\app\src\main\res\drawable-nodpi"
ASSETS_WEB = r"D:\01项目\shiti-quiz\apps\android\app\src\main\assets\web\media"

SQUARE = Image.open(os.path.join(BASE, "art-square.png")).convert("RGB")
PORTRAIT = Image.open(os.path.join(BASE, "art-portrait.png")).convert("RGB")
SPLASH = Image.open(os.path.join(BASE, "art-splash.png")).convert("RGB")
MARK = Image.open(os.path.join(BASE, "android-foreground-1024.png")).convert("RGBA")


def cover(src, size):
    tw, th = size
    ratio = tw / th
    w, h = src.size
    if w / h > ratio:          # source wider -> crop width
        nw = int(round(h * ratio))
        box = ((w - nw) // 2, 0, (w - nw) // 2 + nw, h)
    else:                      # source taller -> crop height
        nh = int(round(w / ratio))
        box = (0, (h - nh) // 2, w, (h - nh) // 2 + nh)
    return src.crop(box).resize((tw, th), Image.LANCZOS)


def write(path, img, alpha):
    out = img.convert("RGBA") if alpha else img.convert("RGB")
    out.save(path, "WEBP", quality=90, method=6)
    print("updated", os.path.basename(path), out.size, "alpha" if alpha else "opaque")


def replace(path, master, alpha):
    size = Image.open(path).size
    write(path, cover(master, size), alpha)


SQUARE_TARGETS = [
    (os.path.join(WEB, n), False) for n in [
        "empty_state_no_question_bank.webp", "home_welcome_avatar.webp",
        "import_question_bank_folder.webp", "loading_waiting_hourglass.webp",
        "mascot_character_sheet.webp", "quiz_in_progress_study.webp",
        "rest_sleep_pillow.webp", "thinking_state_question.webp",
        "wrong_question_review_clipboard.webp",
    ]
] + [
    (os.path.join(AND, n), True) for n in [
        "illus_bank_manage_hint_webp.webp", "illus_empty_state_webp.webp",
        "illus_favorite_hint_webp.webp", "illus_home_welcome.webp",
        "illus_import_hint_webp.webp", "illus_loading_state_webp.webp",
        "illus_me_settings.webp", "illus_practice_hint_webp.webp",
        "illus_rest_state_webp.webp", "illus_thinking_state_webp.webp",
        "illus_wrongbook_hint_webp.webp",
    ]
] + [
    (os.path.join(ASSETS_WEB, n), False) for n in [
        "empty_state_no_question_bank.webp", "home_welcome_avatar.webp",
        "import_question_bank_folder.webp", "loading_waiting_hourglass.webp",
        "mascot_character_sheet.webp", "quiz_in_progress_study.webp",
        "rest_sleep_pillow.webp", "thinking_state_question.webp",
        "wrong_question_review_clipboard.webp",
    ]
] + [
    (os.path.join(AND_MAIN, "home_welcome_avatar.webp"), True),
]

for path, alpha in SQUARE_TARGETS:
    if os.path.exists(path):
        replace(path, SQUARE, alpha)
    else:
        print("missing", path)

for path, master, alpha in [
    (os.path.join(WEB, "splash_mascot.webp"), PORTRAIT, False),
    (os.path.join(WEB, "peeking.webp"), MARK, True),
    (os.path.join(AND, "splash_screen_study.webp"), SPLASH, False),
]:
    if master is MARK:
        size = Image.open(path).size
        m = MARK.copy()
        m.thumbnail((size[0], size[1]), Image.LANCZOS)
        canvas = Image.new("RGBA", size, (0, 0, 0, 0))
        canvas.alpha_composite(m, ((size[0] - m.width) // 2, (size[1] - m.height) // 2))
        write(path, canvas, True)
    else:
        replace(path, master, alpha)
