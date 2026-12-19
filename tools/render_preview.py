#!/usr/bin/env python3
"""
Balni 유튜브영상번역 v1.0/v1.1 — 예상화면 미리보기 렌더러.

안경 HUD 는 실제 앱이 쓰는 `HudLayoutEngine` 좌표(테스트 `PreviewExportTest` 가 내보낸 JSON)를 그대로 그린다.
  · /workspace/downloads/balni-yt-translate/hud_480_subtitle_en.json
  · /workspace/downloads/balni-yt-translate/hud_480_subtitle_ja.json
폰 화면은 MainActivity · SettingsActivity 의 배치·색·문구를 그대로 흉내 낸다.

사용법: python3 tools/render_preview.py
결과:  /workspace/downloads/balni-yt-translate/preview_phone_v1_0_main.png
       /workspace/downloads/balni-yt-translate/preview_phone_v1_0_settings.png
       /workspace/downloads/balni-yt-translate/preview_glasses_v1_0.png
       (저장소 screenshots/ 에도 같은 파일 복사)
"""
import json
import math
import os
from PIL import Image, ImageDraw, ImageFont, ImageFilter

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = "/workspace/downloads/balni-yt-translate"
REPO_SHOTS = os.path.join(BASE, "screenshots")
SANS = "/usr/share/fonts/pickle-hwp/NotoSansCJKkr-Regular.ttf"
MONO = "/usr/share/fonts/pickle-hwp/NotoSansMonoCJKkr-Regular.ttf"

# 앱 리소스(colors.xml)와 같은 색
BG = "#F7F8FA"
SURFACE = "#FFFFFF"
PRIMARY = "#0B7A3B"
PRIMARY_DARK = "#075C2C"
STOP = "#C62828"
TEXT = "#1B1D21"
DIM = "#6B7280"
DIVIDER = "#E5E7EB"
INPUT = "#F9FAFB"
HUD = {"BRIGHT": "#00FF66", "NORMAL": "#00CC52", "DIM": "#007A33"}

_font_cache = {}


def font(size, mono=False):
    key = (size, mono)
    if key not in _font_cache:
        _font_cache[key] = ImageFont.truetype(MONO if mono else SANS, max(8, int(size)))
    return _font_cache[key]


def rounded(d, xy, radius, fill=None, outline=None, width=1):
    d.rounded_rectangle(xy, radius=radius, fill=fill, outline=outline, width=width)


def text_w(d, text, fnt):
    return d.textlength(text, font=fnt)


def draw_bold(d, xy, text, fnt, fill):
    d.text(xy, text, font=fnt, fill=fill, stroke_width=1, stroke_fill=fill)


def wrap_to_width(d, text, fnt, max_w):
    lines = []
    for raw in str(text).split("\n"):
        if raw == "":
            lines.append("")
            continue
        cur = ""
        for ch in raw:
            cand = cur + ch
            if text_w(d, cand, fnt) <= max_w or not cur:
                cur = cand
            else:
                sp = cur.rfind(" ")
                if sp > len(cur) // 2:
                    lines.append(cur[:sp])
                    cur = cur[sp + 1:] + ch
                else:
                    lines.append(cur)
                    cur = ch
        if cur:
            lines.append(cur)
    return lines


# ─────────────────────────────── 안경 HUD 480×640 ───────────────────────────────

def render_hud(frame_path, scale=2):
    with open(frame_path, encoding="utf-8") as f:
        frame = json.load(f)
    w, h = frame["width"] * scale, frame["height"] * scale
    img = Image.new("RGB", (w, h), "#000000")
    d = ImageDraw.Draw(img)
    for r in frame.get("rules", []):
        d.line([r["x1"] * scale, r["y1"] * scale, r["x2"] * scale, r["y2"] * scale],
               fill=HUD[r["shade"]], width=max(1, int(scale * 0.7)))
    for t in frame["texts"]:
        size = max(8, int(round(t["size"] * scale)))
        fnt = font(size, mono=True)
        x, y = t["x"] * scale, t["baseline"] * scale
        anchor = {"LEFT": "ls", "CENTER": "ms", "RIGHT": "rs"}[t["align"]]
        kw = {}
        if t["bold"]:
            kw["stroke_width"] = max(1, int(scale * 0.5))
            kw["stroke_fill"] = HUD[t["shade"]]
        d.text((x, y), t["text"], font=fnt, fill=HUD[t["shade"]], anchor=anchor, **kw)
    return img, frame


def dashed_hline(d, x1, x2, y, color, dash=18, gap=14, width=3):
    x = x1
    while x < x2:
        d.line([x, y, min(x + dash, x2), y], fill=color, width=width)
        x += dash + gap


def build_glasses_preview():
    en_img, en_frame = render_hud(os.path.join(OUT, "hud_480_subtitle_en.json"))
    ja_img, ja_frame = render_hud(os.path.join(OUT, "hud_480_subtitle_ja.json"))

    pad, caption_h, gap, bottom = 44, 132, 44, 150
    W = pad * 2 + en_img.width + gap + ja_img.width
    top = pad + caption_h
    H = top + max(en_img.height, ja_img.height) + bottom
    img = Image.new("RGB", (W, H), "#101214")
    d = ImageDraw.Draw(img)
    d.text((pad, 24), "Balni 유튜브영상번역 v1.0 — 로키드 안경 480×640 · #00FF66 단색 녹색 · 화면 위쪽 30% 안에만 자막",
           font=font(36), fill="#FFFFFF")
    d.text((pad, 78),
           "자막은 위쪽에만 1~2줄, 중앙·하단은 시야 확보를 위해 완전히 비움 · 한국어 더빙(TTS) 없음 · 점선 = 화면 높이 30% 경계(y=192px)",
           font=font(25), fill="#9AA3AE")

    img.paste(en_img, (pad, top))
    rx = pad + en_img.width + gap
    img.paste(ja_img, (rx, top))

    # 상단 30% 경계 점선 (미리보기 설명용)
    for x0 in (pad, rx):
        dashed_hline(d, x0, x0 + en_img.width, top + int(192 * 2), "#1F5C3A", dash=20, gap=16, width=3)

    d.rectangle([pad - 2, top - 2, pad + en_img.width + 1, top + en_img.height + 1], outline="#2A2F35", width=2)
    d.rectangle([rx - 2, top - 2, rx + ja_img.width + 1, top + ja_img.height + 1], outline="#2A2F35", width=2)

    d.text((pad, top + en_img.height + 24),
           "① 기본 — [EN] + 한국어 2줄 + 원문 (중간 크기 · 원문 표시 ON)",
           font=font(25), fill="#C7CED6")
    d.text((rx, top + ja_img.height + 24),
           "② 큰 글자 — [JA] + 한국어 1줄 (원문 숨김)",
           font=font(25), fill="#C7CED6")
    d.text((pad, H - 62),
           "유튜브 소리 → 폰에서 번역 → 블루투스 SPP → 안경 위쪽에 한글 자막만 표시 (화면 중앙·하단 비움)",
           font=font(24), fill="#7D8794")

    out = os.path.join(OUT, "preview_glasses_v1_0.png")
    img.save(out)
    os.makedirs(REPO_SHOTS, exist_ok=True)
    img.save(os.path.join(REPO_SHOTS, "preview_glasses_v1_0.png"))
    return out


# ─────────────────────────────── 폰 화면 ───────────────────────────────

S = 2.75
OUTER = 36
CARD_W = 1080 - OUTER * 2
CARD_PAD = 40


def sp(v):
    return int(round(v * S))


def _gear(d, cx, cy, r, color, hole):
    for i in range(8):
        ang = math.pi * i / 4
        x1, y1 = cx + math.cos(ang) * (r * 0.82), cy + math.sin(ang) * (r * 0.82)
        x2, y2 = cx + math.cos(ang) * (r * 1.32), cy + math.sin(ang) * (r * 1.32)
        d.line([x1, y1, x2, y2], fill=color, width=max(4, int(r * 0.42)))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=color)
    hr = r * 0.44
    d.ellipse([cx - hr, cy - hr, cx + hr, cy + hr], fill=hole)


def _arrow_back(d, cx, cy, size, color):
    d.line([cx + size * 0.55, cy, cx - size * 0.45, cy], fill=color, width=6)
    d.line([cx - size * 0.05, cy - size * 0.5, cx - size * 0.55, cy, cx - size * 0.05, cy + size * 0.5], fill=color, width=6)


def _emoji_img(ch, size):
    try:
        f = ImageFont.truetype("/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf", 109)
        canvas = Image.new("RGBA", (170, 170), (0, 0, 0, 0))
        ImageDraw.Draw(canvas).text((14, 10), ch, font=f, embedded_color=True)
        bbox = canvas.getbbox()
        if bbox is None:
            return None
        return canvas.crop(bbox).resize((size, size), Image.LANCZOS)
    except Exception:
        return None


def _outline_btn(d, x, y, w, h, label, size=32, color=PRIMARY, radius=22):
    rounded(d, [x, y, x + w, y + h], radius=radius, fill=SURFACE, outline=color, width=2)
    fnt = font(size)
    tw = d.textlength(label, font=fnt)
    d.text((x + (w - tw) / 2, y + (h - size) / 2 - 4), label, font=fnt, fill=color)


def _fill_btn(d, x, y, w, h, label, fill, size=34, color="#FFFFFF", radius=24):
    rounded(d, [x, y, x + w, y + h], radius=radius, fill=fill)
    fnt = font(size)
    tw = d.textlength(label, font=fnt)
    d.text((x + (w - tw) / 2, y + (h - size) / 2 - 4), label, font=fnt, fill=color)


def _chip(d, x, y, w, h, label, selected, size=33):
    if selected:
        rounded(d, [x, y, x + w, y + h], radius=20, fill=PRIMARY)
        col = "#FFFFFF"
    else:
        rounded(d, [x, y, x + w, y + h], radius=20, fill=SURFACE, outline=PRIMARY, width=2)
        col = PRIMARY
    fnt = font(size)
    tw = d.textlength(label, font=fnt)
    d.text((x + (w - tw) / 2, y + (h - size) / 2 - 4), label, font=fnt, fill=col)


def _switch_row(d, x, right, y, label, on):
    fnt = font(sp(15))
    draw_bold(d, (x, y), label, fnt, TEXT)
    tw, th = 110, 58
    sx = right - tw
    sy = y - 4
    rounded(d, [sx, sy, sx + tw, sy + th], radius=th // 2, fill=PRIMARY if on else "#E5E7EB")
    cx = sx + (tw - 29 if on else 29)
    d.ellipse([cx - 21, sy + 6, cx + 21, sy + th - 6], fill="#FFFFFF")
    return y + th + 16


def _popup_emoji_label(d, img, x, y, emoji, label, fnt):
    em = _emoji_img(emoji, 50)
    if em is not None:
        img.paste(em, (int(x), int(y)), em)
        tx = x + 50 + 24
    else:
        tx = x
    d.text((tx, y - 2), label, font=fnt, fill=TEXT)


def _draw_main_base():
    """메인 화면(헤더·큰 번역 버튼·요약 1줄·최근 번역 자막). (img, ⚙ 위치)"""
    W = 1080
    pad = 36
    img = Image.new("RGB", (W, 3600), BG)
    d = ImageDraw.Draw(img)

    # 상태 바
    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(28), fill=TEXT)
    d.text((W - 300, 18), "Wi-Fi  5G  100%", font=font(26), fill=TEXT)

    # 헤더 A: 앱 이름 + ⚙
    hy = 86
    draw_bold(d, (pad, hy), "Balni 유튜브영상번역", font(sp(20)), TEXT)
    gb = 126
    gx0, gy0 = W - pad - gb, hy + 2
    rounded(d, [gx0, gy0, gx0 + gb, gy0 + gb], radius=30, fill=SURFACE, outline=DIVIDER, width=2)
    _gear(d, gx0 + gb / 2, gy0 + gb / 2, 30, PRIMARY, SURFACE)

    # 헤더 B: 한 줄 상태 + ROKID 연결 토글 칩 (헤더 A 의 ⚙ 버튼 아래 줄)
    sy = hy + gb + 14
    d.text((pad, sy), "● 대기 중 · ROKID 미연결", font=font(sp(12.5)), fill=DIM)
    chip_label = "ROKID 연결"
    cfnt = font(sp(11.5))
    cw = text_w(d, chip_label, cfnt) + 56
    chpx = 60
    cx0 = W - pad - cw
    rounded(d, [cx0, sy - 8, cx0 + cw, sy - 8 + chpx], radius=chpx // 2, fill=SURFACE, outline=PRIMARY, width=2)
    d.text((cx0 + 28, sy - 8 + (chpx - sp(11.5)) / 2 - 3), chip_label, font=cfnt, fill=PRIMARY)

    y = sy + chpx + 14
    cx = pad + 34
    cw_in = W - 2 * (pad + 34)

    def card(y0, h):
        rounded(d, [pad, y0, W - pad, y0 + h], radius=28, fill=SURFACE, outline=DIVIDER)

    # ① 메인 카드
    note_text = ("한국어 더빙(TTS)은 하지 않습니다 — 번역 자막만 안경 화면 위쪽에 띄웁니다. "
                 "번역 시작을 누르면 화면·오디오 캡처 권한을 한 번 묻습니다.")
    status_text = "번역 시작을 누르면 폰 내부 소리를 읽어 안경 상단에 한글 자막만 띄웁니다 (더빙 없음)"
    note_lines = wrap_to_width(d, note_text, font(sp(12)), cw_in)
    status_lines = wrap_to_width(d, status_text, font(sp(12.5)), cw_in)
    btn_h = 152
    chip_h = 74
    h1 = 34 + 46 + 14 + btn_h + 16 + chip_h + 14 + len(status_lines) * 42 + 12 + 8 + len(note_lines) * 40 + 34
    card(y, h1)
    cy = y + 34
    draw_bold(d, (cx, cy), "유튜브 소리 → 안경 상단 한글 자막", font(sp(16)), TEXT)
    cy += 46 + 14
    _fill_btn(d, cx, cy, cw_in, btn_h, "▶ 번역 시작", PRIMARY, size=48, radius=26)
    cy += btn_h + 16
    rounded(d, [cx, cy, cx + cw_in, cy + chip_h], radius=20, fill=INPUT, outline=DIVIDER)
    draw_bold(d, (cx + 22, cy + (chip_h - 36) // 2 - 2), "감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초", font(sp(13)), PRIMARY_DARK)
    cy += chip_h + 14
    for ln in status_lines:
        d.text((cx, cy), ln, font=font(sp(12.5)), fill=DIM)
        cy += 42
    cy += 12
    for ln in note_lines:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h1 + 24

    # ② 최근 번역 자막 카드
    h2 = 34 + 46 + 16 + 40 + 12 + 2 * 62 + 10 + 40 + 10 + 36 + 34
    card(y, h2)
    cy = y + 34
    draw_bold(d, (cx, cy), "최근 번역 자막", font(sp(16)), TEXT)
    cy += 46 + 16
    draw_bold(d, (cx, cy), "[EN] 영어", font(sp(13)), PRIMARY)
    cy += 40 + 12
    draw_bold(d, (cx, cy), "오늘 영상에서 정말 중요한 걸", font(sp(18)), TEXT)
    cy += 62
    draw_bold(d, (cx, cy), "알려드릴게요", font(sp(18)), TEXT)
    cy += 62 + 10
    d.text((cx, cy), "I've got something really important to show you today", font=font(sp(13)), fill=DIM)
    cy += 40 + 10
    d.text((cx, cy), "Gemini Audio (기본) · 방금", font=font(sp(12)), fill=DIM)
    y += h2 + 12

    # 아래 안내
    bottom_note = ("자막 크기·줄 수·유지 시간·청크 간격·API 키·펌업·후원은 오른쪽 위 톱니바퀴 버튼에 있습니다. "
                   "안경 화면은 위쪽에만 #00FF66 녹색 1~2줄 한글 자막을 띄우고 아래쪽은 비워 둡니다.")
    for ln in wrap_to_width(d, bottom_note, font(sp(12)), W - 2 * pad):
        d.text((pad, y), ln, font=font(sp(12)), fill=DIM)
        y += 40

    img = img.crop((0, 0, W, int(y + 24)))
    return img, (gx0, gy0, gb)


def build_main_preview():
    img, _ = _draw_main_base()
    out = os.path.join(OUT, "preview_phone_v1_0_main.png")
    img.save(out)
    os.makedirs(REPO_SHOTS, exist_ok=True)
    img.save(os.path.join(REPO_SHOTS, "preview_phone_v1_0_main.png"))
    return out


def _draw_popup_over_main():
    main_img, (gx0, gy0, gb) = _draw_main_base()
    W, H = main_img.size
    img = main_img.convert("RGBA")

    pw, rh, pad_v = 680, 132, 16
    ph = pad_v * 2 + rh * 4
    right = W - 36
    left = right - pw
    top = gy0 + gb + 16

    shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle([left, top + 12, left + pw, top + 12 + ph], radius=40, fill=(0, 0, 0, 72))
    shadow = shadow.filter(ImageFilter.GaussianBlur(18))
    img = Image.alpha_composite(img, shadow)

    d = ImageDraw.Draw(img)
    rounded(d, [left, top, left + pw, top + ph], radius=40, fill=SURFACE)
    d.rounded_rectangle([left, top, left + pw, top + ph], radius=40, outline="#ECEFF1", width=2)

    f_row = font(38)
    rows = [("⚙", "자막 · 번역 설정"), ("🔑", "API 입력"), ("🔄", "펌업 (업데이트)"), ("☕", "후원하기")]
    for i, (emoji, label) in enumerate(rows):
        ry = top + pad_v + i * rh
        mid = ry + rh / 2
        em = _emoji_img(emoji, 48)
        tx = left + 44
        if em is not None:
            img.paste(em, (int(tx), int(mid - 24)), em)
        tx += 48 + 24
        d.text((tx, mid - 26), label, font=f_row, fill=TEXT)
    return img.convert("RGB")


def _draw_caption_settings_screen():
    """SettingsActivity — ⚙️ 자막 · 번역 설정 패널."""
    W = 1080
    pad = 36
    img = Image.new("RGB", (W, 4300), BG)
    d = ImageDraw.Draw(img)

    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(28), fill=TEXT)
    d.text((W - 300, 18), "Wi-Fi  5G  100%", font=font(26), fill=TEXT)

    hy = 82
    bb = 104
    rounded(d, [pad, hy, pad + bb, hy + bb], radius=26, fill=SURFACE, outline=DIVIDER, width=2)
    _arrow_back(d, pad + bb / 2, hy + bb / 2, 40, TEXT)
    em = _emoji_img("⚙", 52)
    tx = pad + bb + 24
    if em is not None:
        img.paste(em, (int(tx), int(hy + bb / 2 - 26)), em)
        tx += 52 + 14
    d.text((tx, hy + 22), "자막 · 번역 설정", font=font(46), fill=TEXT)

    y = hy + bb + 26
    cx = pad + 34
    cw = W - 2 * (pad + 34)
    right = W - pad - 34

    def card(y0, h):
        rounded(d, [pad, y0, W - pad, y0 + h], radius=28, fill=SURFACE, outline=DIVIDER)

    def chips(y0, labels, selected_index):
        n = len(labels)
        gap = 16
        bw = (cw - gap * (n - 1)) / n
        for i, lb in enumerate(labels):
            _chip(d, cx + i * (bw + gap), y0, bw, 76, lb, i == selected_index, size=34)
        return y0 + 76 + 10

    # ① 안경 상단 자막
    note1 = "안경 화면은 위쪽에만 #00FF66 녹색 1~2줄 한글 자막을 띄우고 아래쪽은 비워 둡니다. 설정은 바로 저장됩니다."
    note1_lines = wrap_to_width(d, note1, font(sp(12)), cw)
    h1 = 34 + 46 + 20 + 40 + 8 + 76 + 14 + 40 + 8 + 76 + 14 + 40 + 8 + 76 + 16 + 74 + 14 + 74 + 10 + 8 + len(note1_lines) * 40 + 34
    card(y, h1)
    cy = y + 34
    draw_bold(d, (cx, cy), "안경 상단 자막", font(sp(17)), TEXT)
    cy += 46 + 20
    d.text((cx, cy), "글자 크기 (480px 안경 화면 기준)", font=font(sp(13)), fill=DIM)
    cy += 40 + 8
    cy = chips(cy, ["소", "중", "대"], 1)
    cy += 4
    d.text((cx, cy), "자막 줄 수", font=font(sp(13)), fill=DIM)
    cy += 40 + 8
    cy = chips(cy, ["1줄", "2줄"], 1)
    cy += 4
    d.text((cx, cy), "자막 유지 시간", font=font(sp(13)), fill=DIM)
    cy += 40 + 8
    cy = chips(cy, ["3초", "5초", "8초"], 1)
    cy += 6
    cy = _switch_row(d, cx, right, cy, "원문 작게 함께 보기", True)
    cy = _switch_row(d, cx, right, cy, "감지 언어 뱃지 표시 ([EN])", True)
    cy += 8
    for ln in note1_lines:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h1 + 24

    # ② 소리 캡처 · 번역
    note2a = "유튜브 등 폰 내부 소리를 16kHz 모노로 잘라 무음(VAD)은 건너뛰고 번역합니다. 번역은 안경 상단 한글 자막으로만 표시하며 한국어 더빙(TTS)은 하지 않습니다."
    note2b = "연속 0 샘플(무음)이 10초 이어지면 DRM·캡처 차단으로 안내합니다."
    n2a = wrap_to_width(d, note2a, font(sp(12)), cw)
    n2b = wrap_to_width(d, note2b, font(sp(12)), cw)
    h2 = 34 + 46 + 20 + 40 + 8 + 76 + 14 + len(n2a) * 40 + 12 + len(n2b) * 40 + 34
    card(y, h2)
    cy = y + 34
    draw_bold(d, (cx, cy), "소리 캡처 · 번역", font(sp(17)), TEXT)
    cy += 46 + 20
    d.text((cx, cy), "청크 간격 (짧을수록 빠르지만 API 호출이 늘어요)", font=font(sp(13)), fill=DIM)
    cy += 40 + 8
    cy = chips(cy, ["1.5초", "2.0초", "3.0초"], 1)
    cy += 6
    for ln in n2a:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    cy += 8
    for ln in n2b:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h2 + 24

    # ③ 업데이트 · 진단
    note3 = "앱이 예외로 비정상 종료되면 원인을 이 휴대폰(앱 내부 저장소)에만 기록합니다. 서버로 보내지 않습니다."
    n3 = wrap_to_width(d, note3, font(sp(12)), cw)
    h3 = 34 + 46 + 32 + 74 + 18 + 40 + 10 + 76 + 12 + len(n3) * 40 + 34
    card(y, h3)
    cy = y + 34
    draw_bold(d, (cx, cy), "업데이트 · 진단", font(sp(17)), TEXT)
    cy += 46 + 32
    cy = _switch_row(d, cx, right, cy, "연결 시 안경 자동 펌업 (기본 켜짐)", True)
    cy += 18
    d.text((cx, cy), "최근 오류 기록 없음", font=font(sp(13)), fill=DIM)
    cy += 40 + 10
    bw = (cw - 14) / 2
    _outline_btn(d, cx, cy, bw, 76, "기록 보기", size=30, radius=20)
    _outline_btn(d, cx + bw + 14, cy, bw, 76, "기록 지우기", size=30, radius=20)
    cy += 76 + 12
    for ln in n3:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h3 + 20

    img = img.crop((0, 0, W, int(y + 20)))
    return img


def build_settings_preview():
    left_img = _draw_popup_over_main()
    right_img = _draw_caption_settings_screen()
    pad, caption_h, gap = 36, 104, 36
    W = pad * 2 + left_img.width + gap + right_img.width
    top = pad + caption_h
    H = top + max(left_img.height, right_img.height) + pad + 58
    img = Image.new("RGB", (W, H), "#101214")
    d = ImageDraw.Draw(img)
    d.text((pad, 20), "Balni 유튜브영상번역 v1.0 — 설정 드롭다운 4줄 · 자막 · 번역 설정", font=font(30), fill="#FFFFFF")
    d.text((pad, 64),
           "왼쪽: 메인 우측 상단 톱니 버튼을 누르면 뜨는 둥근 흰색 팝업(자막 · 번역 설정 · API 입력 · 펌업 · 후원하기)  ·  "
           "오른쪽: 자막 · 번역 설정 화면(글자 크기 · 줄 수 · 유지 시간 · 청크 간격 · 자동 펌업 · 크래시 기록)",
           font=font(22), fill="#9AA3AE")
    img.paste(left_img, (pad, top))
    rx = pad + left_img.width + gap
    img.paste(right_img, (rx, top))
    d.rectangle([pad - 2, top - 2, pad + left_img.width + 1, top + left_img.height + 1], outline="#2A2F35")
    d.rectangle([rx - 2, top - 2, rx + right_img.width + 1, top + right_img.height + 1], outline="#2A2F35")
    d.text((pad, H - 44),
           "팝업 4줄: 자막 · 번역 설정 / API 입력 / 펌업 (업데이트) / 후원하기  —  새 APK 내려받기는 펌업 비밀번호 게이트 · 자동 펌업 기본 ON",
           font=font(22), fill="#9AA3AE")
    out = os.path.join(OUT, "preview_phone_v1_0_settings.png")
    img.save(out)
    os.makedirs(REPO_SHOTS, exist_ok=True)
    img.save(os.path.join(REPO_SHOTS, "preview_phone_v1_0_settings.png"))
    return out



# ─────────────────────────── v1.1 예상화면 (마이크 듣기 · API 키 보기/복사) ───────────────────────────


def _plain(text):
    """Pillow 기본 폰트로는 컬러 이모지를 못 그리므로 미리보기 글자에서만 이모지를 뺀다 (실제 앱은 이모지 그대로 표시)."""
    for e in ("👁️", "👁", "📋", "🙈", "🎤", "🔑", "⚙️", "🔄", "☕"):
        text = text.replace(e, "")
    return text.replace("  ", " ")


def _status_bar(d, W):
    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(28), fill=TEXT)
    d.text((W - 300, 18), "Wi-Fi  5G  100%", font=font(26), fill=TEXT)


def _fill_btn_emoji(img, d, x, y, w, h, emoji, label, fill, size=34, color="#FFFFFF", radius=24, outline=None):
    rounded(d, [x, y, x + w, y + h], radius=radius, fill=fill, outline=outline, width=2 if outline else 1)
    fnt = font(size)
    tw = d.textlength(label, font=fnt)
    em = _emoji_img(emoji, size + 12) if emoji else None
    ew = (size + 12 + 10) if em is not None else 0
    sx = x + (w - (tw + ew)) / 2
    if em is not None:
        img.paste(em, (int(sx), int(y + (h - (size + 12)) / 2)), em)
    d.text((sx + ew, y + (h - size) / 2 - 4), label, font=fnt, fill=color)


def _text_with_emoji(img, d, x, y, emoji, text, fnt, fill, emoji_size=None):
    em_size = emoji_size or int(fnt.size * 1.15)
    em = _emoji_img(emoji, em_size) if emoji else None
    if em is not None:
        img.paste(em, (int(x), int(y - em_size * 0.12)), em)
        x += em_size + 10
    d.text((x, y), text, font=fnt, fill=fill)
    return x


def _draw_main_v11(source="internal", blocked=False, link_on=True, connected=True):
    """v1.1 메인 화면 — 입력 소스 세그먼트 칩(`내부 소리` / `마이크`) · 1탭 마이크 전환 버튼."""
    W, pad = 1080, 36
    img = Image.new("RGB", (W, 3600), BG)
    d = ImageDraw.Draw(img)
    _status_bar(d, W)

    hy = 86
    draw_bold(d, (pad, hy), "Balni 유튜브영상번역", font(sp(20)), TEXT)
    gb = 126
    gx0, gy0 = W - pad - gb, hy + 2
    rounded(d, [gx0, gy0, gx0 + gb, gy0 + gb], radius=30, fill=SURFACE, outline=DIVIDER, width=2)
    _gear(d, gx0 + gb / 2, gy0 + gb / 2, 30, PRIMARY, SURFACE)

    # 헤더 B — 상태 + ROKID 연결 토글 칩
    sy = hy + gb + 14
    if source == "mic":
        state_col = PRIMARY if not blocked else STOP
        tail = "마이크 듣기 · " + ("ROKID 연결됨" if connected else "ROKID 연결 대기")
        if blocked:
            tail = "마이크 듣기 · ⚠ 무음 (마이크 확인)"
        fnt_h = font(sp(12.5))
        head = "● 번역 중 · "
        d.text((pad, sy), head, font=fnt_h, fill=state_col)
        hx = pad + text_w(d, head, fnt_h)
        em = _emoji_img("🎤", 34)
        if em is not None:
            img.paste(em, (int(hx + 2), sy - 4), em)
            hx += 34 + 8
        d.text((hx, sy), tail, font=fnt_h, fill=state_col)
    else:
        state = "● 번역 중 · ⚠ 캡처 차단 (DRM 의심)" if blocked else "● 대기 중 · ROKID 미연결"
        d.text((pad, sy), state, font=font(sp(12.5)), fill=STOP if blocked else DIM)

    chip_label = "ROKID 연결됨" if (link_on and connected) else "ROKID 연결"
    cfnt = font(sp(11.5))
    cw = text_w(d, chip_label, cfnt) + 56
    chpx = 60
    cx0 = W - pad - cw
    rounded(d, [cx0, sy - 8, cx0 + cw, sy - 8 + chpx], radius=chpx // 2,
            fill=PRIMARY if (link_on and connected) else SURFACE,
            outline=PRIMARY, width=2)
    d.text((cx0 + 28, sy - 8 + (chpx - sp(11.5)) / 2 - 3), chip_label, font=cfnt,
           fill="#FFFFFF" if (link_on and connected) else PRIMARY)

    y = sy + chpx + 14
    cx = pad + 34
    cw_in = W - 2 * (pad + 34)

    summary = ("감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초" if source == "internal"
               else "감지: 자동 · 마이크 듣기 · 안경 상단 자막 · 지연 약 1.5~3초")
    if source == "internal":
        status_text = ("⚠ 캡처 차단 — 0 샘플이 계속돼요. DRM 영상은 자막을 읽을 수 없어요. "
                       "Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요") if blocked else \
                      "● 대기 중입니다 — ▶ 번역 시작을 누르면 폰 내부 소리를 읽습니다"
    else:
        status_text = ("⚠ 마이크에 소리가 들어오지 않아요 — 스피커 볼륨을 올리고 마이크를 가리지 않았는지 확인해 주세요"
                       if blocked else
                       "● 마이크로 듣고 있어요 — 유튜브 앱 소리를 스피커로 재생하면 안경 상단에 한글 자막이 뜹니다 (정상 음량 유지)")
    note_text = ("한국어 더빙(TTS)은 하지 않습니다 — 번역 자막만 안경 화면 위쪽에 띄웁니다. "
                 "내부 소리는 화면·오디오 캡처 권한을 한 번 묻고, 마이크 듣기는 묻지 않고 바로 시작합니다.")
    status_lines = wrap_to_width(d, _plain(status_text), font(sp(12.5)), cw_in)
    note_lines = wrap_to_width(d, _plain(note_text), font(sp(12)), cw_in)

    show_switch = blocked and source == "internal"
    switch_h = 112 if show_switch else 0
    btn_h = 152
    chip_h = 74
    seg_h = 78
    h1 = (34 + 46 + 14 + btn_h + 16 + chip_h + 12 + seg_h + 14 + len(status_lines) * 44
          + (16 + switch_h if show_switch else 0) + 14 + 8 + len(note_lines) * 40 + 34)
    rounded(d, [pad, y, W - pad, y + h1], radius=28, fill=SURFACE, outline=DIVIDER)
    cy = y + 34
    draw_bold(d, (cx, cy), "유튜브 소리 → 안경 상단 한글 자막", font(sp(16)), TEXT)
    cy += 46 + 14
    if blocked or source == "mic":
        _fill_btn_emoji(img, d, cx, cy, cw_in, btn_h, None if source == "mic" else None,
                        "■ 번역 중지", STOP, size=48, radius=26)
    else:
        _fill_btn_emoji(img, d, cx, cy, cw_in, btn_h, None, "▶ 번역 시작", PRIMARY, size=48, radius=26)
    cy += btn_h + 16
    rounded(d, [cx, cy, cx + cw_in, cy + chip_h], radius=20, fill=INPUT, outline=DIVIDER)
    draw_bold(d, (cx + 22, cy + (chip_h - 36) // 2 - 2), summary, font(sp(13)), PRIMARY_DARK)
    cy += chip_h + 12

    # 입력 소스 세그먼트 칩 2개 (`내부 소리` / `마이크`)
    gap = 16
    sw = (cw_in - gap) / 2
    _chip(d, cx, cy, sw, seg_h, "내부 소리", source == "internal", size=36)
    _chip(d, cx + sw + gap, cy, sw, seg_h, "마이크", source == "mic", size=36)
    cy += seg_h + 14

    body_col = "#8A4B00" if blocked else PRIMARY_DARK
    for ln in status_lines:
        d.text((cx, cy), ln, font=font(sp(12.5)), fill=body_col)
        cy += 44
    if show_switch:
        cy += 16
        _fill_btn_emoji(img, d, cx, cy, cw_in, switch_h, "🎤", "마이크 모드로 1탭 전환", PRIMARY, size=44, radius=24)
        cy += switch_h
    cy += 14 + 8
    for ln in note_lines:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h1 + 24

    # 최근 번역 자막 카드
    h2 = 34 + 46 + 16 + 40 + 12 + 2 * 62 + 10 + 40 + 10 + 36 + 34
    rounded(d, [pad, y, W - pad, y + h2], radius=28, fill=SURFACE, outline=DIVIDER)
    cy = y + 34
    draw_bold(d, (cx, cy), "최근 번역 자막", font(sp(16)), TEXT)
    cy += 46 + 16
    draw_bold(d, (cx, cy), "[EN] 영어", font(sp(13)), PRIMARY)
    cy += 40 + 12
    draw_bold(d, (cx, cy), "오늘 영상에서 정말 중요한 걸", font(sp(18)), TEXT)
    cy += 62
    draw_bold(d, (cx, cy), "알려드릴게요", font(sp(18)), TEXT)
    cy += 62 + 10
    d.text((cx, cy), "I've got something really important to show you today", font=font(sp(13)), fill=DIM)
    cy += 40 + 10
    d.text((cx, cy), "Gemini Audio (기본) · 방금", font=font(sp(12)), fill=DIM)
    y += h2 + 12

    bottom_note = ("자막 크기·줄 수·유지 시간·청크 간격·API 키·펌업·후원은 오른쪽 위 톱니바퀴 버튼에 있습니다. "
                   "안경 화면은 위쪽에만 #00FF66 녹색 1~2줄 한글 자막을 띄우고 아래쪽은 비워 둡니다.")
    for ln in wrap_to_width(d, bottom_note, font(sp(12)), W - 2 * pad):
        d.text((pad, y), ln, font=font(sp(12)), fill=DIM)
        y += 40

    img = img.crop((0, 0, W, int(y + 24)))
    return img


def build_main_v11_preview():
    left = _draw_main_v11(source="internal", blocked=True, link_on=True, connected=False)
    right = _draw_main_v11(source="mic", blocked=False, link_on=True, connected=True)
    pad, caption_h, gap = 36, 104, 36
    W = pad * 2 + left.width + gap + right.width
    top = pad + caption_h
    H = top + max(left.height, right.height) + pad + 58
    img = Image.new("RGB", (W, H), "#101214")
    d = ImageDraw.Draw(img)
    d.text((pad, 20), "Balni 유튜브영상번역 v1.1 — 입력 소스 세그먼트 칩(`내부 소리` / `마이크`) · 마이크 모드 · 1탭 전환",
           font=font(30), fill="#FFFFFF")
    d.text((pad, 64),
           "왼쪽: 내부 소리에서 0 샘플(캡처 차단) — Chrome 브라우저 안내 + 마이크 모드로 1탭 전환 버튼  ·  "
           "오른쪽: 마이크 듣기(MediaProjection 동의 창 없음 · 정상 음량 안내)",
           font=font(22), fill="#9AA3AE")
    img.paste(left, (pad, top))
    rx = pad + left.width + gap
    img.paste(right, (rx, top))
    d.rectangle([pad - 2, top - 2, pad + left.width + 1, top + left.height + 1], outline="#2A2F35")
    d.rectangle([rx - 2, top - 2, rx + right.width + 1, top + right.height + 1], outline="#2A2F35")
    d.text((pad, H - 44),
           "내부 소리 = 유튜브 앱이 막으면 0 샘플 → Chrome 또는 마이크로 1탭 전환  ·  마이크 = 스피커·TV 소리를 마이크로 듣기 (정상 음량 유지)",
           font=font(22), fill="#9AA3AE")
    out = os.path.join(OUT, "preview_phone_v1_1_main.png")
    img.save(out)
    os.makedirs(REPO_SHOTS, exist_ok=True)
    img.save(os.path.join(REPO_SHOTS, "preview_phone_v1_1_main.png"))
    return out


ENGINES_V11 = [
    ("Gemini Audio (기본) · 무료 티어", "오디오 → 언어 자동 감지 → 한국어 자막 (한 번에)"),
    ("OpenAI Whisper+GPT · 사용량 과금", "Whisper STT 받아쓰기 → GPT 한국어 번역 (두 단계)"),
    ("Groq Whisper+Llama · 무료 티어", "Whisper large-v3-turbo 받아쓰기 → Llama 한국어 번역 (두 단계)"),
]


def _draw_api_v11(visible=False, copied=False):
    """v1.1 🔑 API 입력 — API 키 필드 아래 `👁️ 보기`(`🙈 숨기기`) · `📋 복사` 버튼."""
    W, pad = 1080, 36
    img = Image.new("RGB", (W, 2600), BG)
    d = ImageDraw.Draw(img)
    _status_bar(d, W)

    hy, bb = 82, 104
    rounded(d, [pad, hy, pad + bb, hy + bb], radius=26, fill=SURFACE, outline=DIVIDER, width=2)
    _arrow_back(d, pad + bb / 2, hy + bb / 2, 40, TEXT)
    tx = pad + bb + 24
    em = _emoji_img("🔑", 52)
    if em is not None:
        img.paste(em, (int(tx), int(hy + bb / 2 - 26)), em)
        tx += 52 + 14
    d.text((tx, hy + 22), "API 입력", font=font(46), fill=TEXT)

    y = hy + bb + 26
    cx = pad + 34
    cw = W - 2 * (pad + 34)
    right = W - pad - 34

    # ① 번역 엔진 카드
    detail_text = "오디오 조각을 Gemini 에 그대로 보내 받아쓰기와 번역을 한 번에 받습니다. 기본 엔진이고 무료 티어 안에서 쓸 수 있습니다."
    detail_lines = wrap_to_width(d, detail_text, font(sp(12)), cw)
    h1 = 34 + 46 + 20 + 40 + 8 + 3 * 150 + 16 + 44 + 10 + len(detail_lines) * 40 + 34
    rounded(d, [pad, y, W - pad, y + h1], radius=28, fill=SURFACE, outline=DIVIDER)
    cy = y + 34
    draw_bold(d, (cx, cy), "번역 엔진", font(sp(17)), TEXT)
    cy += 46 + 20
    d.text((cx, cy), "엔진 선택 — 모두 본인 API 키로만 동작합니다", font=font(sp(13)), fill=DIM)
    cy += 40 + 8
    for i, (line1, line2) in enumerate(ENGINES_V11):
        selected = i == 0
        fs = sp(13)
        while fs > sp(9) and text_w(d, line2, font(fs)) > cw - 48:
            fs -= 1
        if selected:
            rounded(d, [cx, cy, cx + cw, cy + 136], radius=22, fill=PRIMARY)
            d.text((cx + 24, cy + 26), line1, font=font(sp(13.5)), fill="#FFFFFF")
            d.text((cx + 24, cy + 74), line2, font=font(fs), fill="#E8F5EC")
        else:
            rounded(d, [cx, cy, cx + cw, cy + 136], radius=22, fill=SURFACE, outline=PRIMARY, width=2)
            d.text((cx + 24, cy + 26), line1, font=font(sp(13.5)), fill=PRIMARY)
            d.text((cx + 24, cy + 74), line2, font=font(fs), fill=PRIMARY)
        cy += 136 + 14
    cy += 2
    draw_bold(d, (cx, cy), "오디오 → 언어 자동 감지 → 한국어 자막 (한 번에)", font(sp(13.5)), PRIMARY_DARK)
    cy += 44 + 10
    for ln in detail_lines:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h1 + 24

    # ② API 키 카드
    mask_text = "저장 상태: AIza…7Kd2 (저장됨, 39자)" if visible else "저장 상태: AIza…7Kd2 (저장됨, 39자)"
    field_text = "AIzaSyDEMO-EXAMPLE-KEY-0000000007Kd2" if visible else "•" * 27
    note1 = "키는 이 휴대폰에만 저장됩니다 — 소스·APK·GitHub 저장소에 들어가지 않습니다. 화면·로그에도 원문을 남기지 않습니다."
    note2 = "👁️ 보기로 이 화면에서만 잠깐 펼쳐 확인하고 📋 복사로 다른 앱에 붙여넣을 수 있습니다. 펌업 비밀번호는 계속 •••• 로 숨겨지며 보기·복사가 되지 않습니다."
    n1 = wrap_to_width(d, _plain(note1), font(sp(12)), cw)
    n2 = wrap_to_width(d, _plain(note2), font(sp(12)), cw)
    btn_toggle = "숨기기" if visible else "보기"
    toggle_emoji = "🙈" if visible else "👁️"
    h2 = (34 + 46 + 8 + 36 + 14 + 104 + 16 + 96 + 16 + 96 + 10 + 40 + 10 + len(n1) * 40 + 12 + len(n2) * 40 + 34)
    rounded(d, [pad, y, W - pad, y + h2], radius=28, fill=SURFACE, outline=DIVIDER)
    cy = y + 34
    draw_bold(d, (cx, cy), "API 키 — Gemini API 키", font(sp(17)), TEXT)
    cy += 46 + 8
    d.text((cx, cy), mask_text, font=font(sp(12.5)), fill=DIM)
    cy += 36 + 14
    # 입력 칸
    rounded(d, [cx, cy, cx + cw, cy + 104], radius=20, fill=INPUT, outline=DIVIDER, width=2)
    d.text((cx + 24, cy + 30), field_text, font=font(sp(15), mono=False), fill=TEXT if visible else DIM)
    cy += 104 + 16
    # 👁️ 보기/숨기기 · 📋 복사 버튼 줄 (같은 폭 두 개)
    bw = (cw - 16) / 2
    _fill_btn_emoji(img, d, cx, cy, bw, 96, toggle_emoji,
                    ("숨기기" if visible else "보기"), SURFACE, size=34, color=PRIMARY, radius=22, outline=PRIMARY)
    _fill_btn_emoji(img, d, cx + bw + 16, cy, bw, 96, "📋", "복사", SURFACE, size=34, color=PRIMARY, radius=22, outline=PRIMARY)
    cy += 96 + 16
    _fill_btn_emoji(img, d, cx, cy, cw, 96, None, "설정 저장", PRIMARY, size=34, radius=22)
    cy += 96 + 10
    d.text((cx, cy), "✓ API 키가 저장되었습니다", font=font(sp(12.5)), fill=PRIMARY)
    cy += 40 + 10
    for ln in n1:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    cy += 12
    for ln in n2:
        d.text((cx, cy), ln, font=font(sp(12)), fill=DIM)
        cy += 40
    y += h2 + 30

    img = img.crop((0, 0, W, int(y + 10)))
    if copied:
        # 안드로이드 토스트처럼 화면 아래쪽에 검은 알약 `복사됐어요` (겹침 없이 아래 여백에 그림)
        base = Image.new("RGB", (W, img.height + 150), BG)
        base.paste(img, (0, 0))
        img = base
        overlay = ImageDraw.Draw(img)
        label = "복사됐어요"
        f = font(sp(14))
        tw = overlay.textlength(label, font=f)
        pw, ph = tw + 96, 92
        px = (W - pw) / 2
        py = img.height - 110
        rounded(overlay, [px, py, px + pw, py + ph], radius=ph // 2, fill="#2B2F33")
        overlay.text((px + 48, py + 24), label, font=f, fill="#FFFFFF")
    return img


def build_api_v11_preview():
    left = _draw_api_v11(visible=False, copied=False)
    right = _draw_api_v11(visible=True, copied=True)
    pad, caption_h, gap = 36, 104, 36
    W = pad * 2 + left.width + gap + right.width
    top = pad + caption_h
    H = top + max(left.height, right.height) + pad + 58
    img = Image.new("RGB", (W, H), "#101214")
    d = ImageDraw.Draw(img)
    d.text((pad, 20), "Balni 유튜브영상번역 v1.1 — API 입력 · API 키 보기/숨기기 + 복사",
           font=font(30), fill="#FFFFFF")
    d.text((pad, 64),
           "왼쪽: 기본 숨김(••••) 상태 — 입력 칸 바로 아래 [보기] · [복사]  ·  "
           "오른쪽: [보기] 를 누르면 평문으로 펼쳐지고 [숨기기] 로 바뀜, [복사] → '복사됐어요' 토스트",
           font=font(22), fill="#9AA3AE")
    img.paste(left, (pad, top))
    rx = pad + left.width + gap
    img.paste(right, (rx, top))
    d.rectangle([pad - 2, top - 2, pad + left.width + 1, top + left.height + 1], outline="#2A2F35")
    d.rectangle([rx - 2, top - 2, rx + right.width + 1, top + right.height + 1], outline="#2A2F35")
    d.text((pad, H - 44),
           "Gemini · OpenAI · Groq 모든 엔진 키에 같은 정책 · 엔진을 바꾸면 다시 숨김 · 펌업 비밀번호는 계속 •••• 마스킹(보기·복사 없음)",
           font=font(22), fill="#9AA3AE")
    out = os.path.join(OUT, "preview_phone_v1_1_api.png")
    img.save(out)
    os.makedirs(REPO_SHOTS, exist_ok=True)
    img.save(os.path.join(REPO_SHOTS, "preview_phone_v1_1_api.png"))
    return out


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    print(build_main_preview())
    print(build_settings_preview())
    print(build_glasses_preview())
    print(build_main_v11_preview())
    print(build_api_v11_preview())
