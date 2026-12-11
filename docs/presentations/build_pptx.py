"""Build the editable PPTX (Google Slides import) from the Marp source slides.md.

Same palette as the Marp theme; Arial and Courier New only so Google Slides keeps the layout.
Usage: uv run --with python-pptx --with pillow docs/presentations/build_pptx.py
Writes docs/presentations/<repo-name>.pptx; the footer comes from the `footer:` in the Marp front matter.
"""

import re
import shutil
import zipfile
from pathlib import Path

from PIL import Image, ImageFont
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Emu, Inches, Pt

HERE = Path(__file__).parent
SRC = HERE / "slides.md"
OUT = HERE / f"{HERE.resolve().parents[1].name}.pptx"
FOOTER_MATCH = re.search(r"^footer:\s*'?([^'\n]*)'?", SRC.read_text(), re.MULTILINE)
FOOTER = FOOTER_MATCH.group(1) if FOOTER_MATCH else ""

INK = RGBColor(0x0B, 0x15, 0x30)
TEXT = RGBColor(0x1E, 0x29, 0x3B)
MUTED = RGBColor(0x64, 0x74, 0x8B)
TEAL = RGBColor(0x14, 0xB8, 0xA6)
TEAL_DARK = RGBColor(0x0F, 0x76, 0x6E)
TEAL_SOFT = RGBColor(0xEC, 0xFD, 0xF9)
INDIGO = RGBColor(0x63, 0x66, 0xF1)
BG = RGBColor(0xF8, 0xFA, 0xFC)
CODE_BG = RGBColor(0x0F, 0x17, 0x2A)
CODE_FG = RGBColor(0xE2, 0xE8, 0xF0)
WHITE = RGBColor(0xFF, 0xFF, 0xFF)
ZEBRA = RGBColor(0xF1, 0xF5, 0xF9)
LEAD_BG = RGBColor(0x0F, 0x1A, 0x40)
LEAD_SUB = RGBColor(0xCB, 0xD5, 0xE1)
LEAD_TITLE = RGBColor(0x99, 0xF6, 0xE4)

W, H = Inches(13.333), Inches(7.5)
LEFT, RIGHT_EDGE = Inches(0.85), Inches(13.333 - 0.85)
CONTENT_W = RIGHT_EDGE - LEFT
BOTTOM = Inches(6.85)  # footer line starts at 7.0in
LINE = 1.2  # line height in em, as Google Slides and Keynote lay out single spacing

# Text is laid out by measuring it with the real fonts: Google Slides wraps long lines and does not shrink text
# boxes, so fixed offsets made titles and bullets overlap the next block.
FONT_DIRS = [Path("/System/Library/Fonts/Supplemental"), Path("/usr/share/fonts/truetype/msttcorefonts"),
             Path("C:/Windows/Fonts")]
FONT_FILES = {"regular": ["Arial.ttf", "arial.ttf"], "bold": ["Arial Bold.ttf", "arialbd.ttf"],
              "mono": ["Courier New.ttf", "cour.ttf"]}
_fonts = {}


def font(style):
    if style not in _fonts:
        path = next((d / n for d in FONT_DIRS for n in FONT_FILES[style] if (d / n).exists()), None)
        _fonts[style] = ImageFont.truetype(str(path), 100) if path else None
    return _fonts[style]


def text_width(text, size, style="regular"):
    """Width in points of text at size pt (fallback: 0.55 em per char, 0.6 for mono)."""
    f = font(style)
    if f is None:
        return len(text) * size * (0.6 if style == "mono" else 0.55)
    return f.getlength(text) * size / 100


def plain(text):
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
    text = re.sub(r"<((?:https?://|[^\s>]+@)[^>]+)>", r"\1", text)
    return re.sub(r"\*\*|`", "", text)


def line_count(text, size, width, style="regular"):
    """Lines the text wraps to in a box `width` EMU wide (greedy word wrap, 4% safety margin)."""
    limit = width / 12700 * 0.96
    total = 0
    for para in plain(text).split("\n"):
        lines, current = 1, ""
        for word in para.split(" "):
            trial = f"{current} {word}" if current else word
            if current and text_width(trial, size, style) > limit:
                lines, current = lines + 1, word
            else:
                current = trial
        total += lines
    return total


def text_height(lines, size):
    return Pt(lines * size * LINE)


def parse(md: str):
    body = re.sub(r"\A---\n[\s\S]*?\n---\n", "", md)
    slides = []
    for raw in re.split(r"\n---\n", body):
        notes = "\n".join(m.strip() for m in re.findall(r"<!--\s*(?!_)([\s\S]*?)-->", raw)
                          if not m.strip().startswith("_"))
        cls = re.search(r"<!--\s*_class:\s*(\w+)", raw)
        text = re.sub(r"<!--[\s\S]*?-->", "", raw).strip()
        slides.append({"cls": cls.group(1) if cls else "", "md": text, "notes": notes})
    return slides


def blocks(md: str):
    """Yield (kind, payload) blocks: h1, h2, ul, ol, p, table, code, img."""
    lines = md.split("\n")
    i = 0
    while i < len(lines):
        line = lines[i]
        if not line.strip():
            i += 1
        elif line.startswith("```"):
            j = i + 1
            while not lines[j].startswith("```"):
                j += 1
            yield "code", "\n".join(lines[i + 1:j])
            i = j + 1
        elif line.startswith("# "):
            yield "h1", line[2:].strip()
            i += 1
        elif line.startswith("## "):
            yield "h2", line[3:].strip()
            i += 1
        elif line.startswith("!["):
            yield "img", re.search(r"\((.+?)\)", line).group(1)
            i += 1
        elif line.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].startswith("|"):
                cells = [c.strip() for c in lines[i].strip("|").split("|")]
                if not all(re.fullmatch(r"-+", c) for c in cells):
                    rows.append(cells)
                i += 1
            yield "table", rows
        elif re.match(r"(- |\d+\. )", line):
            ordered = bool(re.match(r"\d+\. ", line))
            items = []
            while i < len(lines) and re.match(r"(- |\d+\. )", lines[i]):
                items.append(re.sub(r"^(- |\d+\. )", "", lines[i]))
                i += 1
            yield ("ol" if ordered else "ul"), items
        else:
            para = []
            while i < len(lines) and lines[i].strip() and not re.match(r"(- |\d+\. |#|\||```|!\[)", lines[i]):
                para.append(lines[i].strip())
                i += 1
            yield "p", "\n".join(para)


def runs(paragraph, text, size, color, bold_color=None, font="Arial"):
    """Add Markdown inline runs (**bold**, `code`, [link](url)) to a paragraph."""
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
    text = re.sub(r"<((?:https?://|[^\s>]+@)[^>]+)>", r"\1", text)
    for part in re.split(r"(\*\*[^*]+\*\*|`[^`]+`)", text):
        if not part:
            continue
        r = paragraph.add_run()
        f = r.font
        f.size, f.name, f.color.rgb = Pt(size), font, color
        if part.startswith("**"):
            r.text, f.bold = part[2:-2].replace("`", ""), True  # code inside bold: keep bold, drop ticks
            f.color.rgb = bold_color or color
        elif part.startswith("`"):
            r.text, f.name = part[1:-1], "Courier New"
            f.color.rgb = TEAL_DARK if color != WHITE else LEAD_TITLE
        else:
            r.text = part


def rect(slide, x, y, w, h, fill, shape=MSO_SHAPE.RECTANGLE):
    s = slide.shapes.add_shape(shape, x, y, w, h)
    s.fill.solid()
    s.fill.fore_color.rgb = fill
    s.line.fill.background()
    s.shadow.inherit = False
    return s


def textbox(slide, x, y, w, h):
    tb = slide.shapes.add_textbox(x, y, w, h)
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = 0
    return tb, tf


def background(slide, color):
    fill = slide.background.fill
    fill.solid()
    fill.fore_color.rgb = color


def lead_slide(slide, md):  # noqa: C901
    background(slide, LEAD_BG)
    rect(slide, Inches(9.5), 0, Inches(3.833), H, RGBColor(0x13, 0x3A, 0x55))
    rect(slide, Inches(1.2), Inches(1.55), Inches(1.1), Inches(0.1), TEAL)
    y = Inches(1.9)
    width = Inches(10.5)
    first_p = True
    for kind, payload in blocks(md):
        if kind == "h1":
            # largest size that keeps the title on at most two lines
            size = next((s for s in (54, 48, 44, 40) if line_count(payload, s, width, "bold") <= 2), 36)
            h = text_height(line_count(payload, size, width, "bold"), size)
            _, tf = textbox(slide, Inches(1.2), y, width, h)
            runs(tf.paragraphs[0], payload, size, WHITE)
            for r in tf.paragraphs[0].runs:
                r.font.bold = True
            y += h + Inches(0.3)
        elif kind == "h2":
            h = text_height(line_count(payload, 26, width), 26)
            _, tf = textbox(slide, Inches(1.2), y, width, h)
            runs(tf.paragraphs[0], payload, 26, LEAD_SUB)
            y += h + Inches(0.35)
        elif kind == "p":
            size = 18 if first_p else 16
            h = text_height(line_count(payload, size, width), size)
            _, tf = textbox(slide, Inches(1.2), y, width, h)
            for k, line in enumerate(payload.split("\n")):
                para = tf.paragraphs[0] if k == 0 else tf.add_paragraph()
                color = LEAD_TITLE if ("github.com" in line and "|" not in line) or "@" in line else LEAD_SUB
                runs(para, line, size, color, bold_color=WHITE)
            y += h + Inches(0.3)
            first_p = False


def chrome(slide, number):
    background(slide, BG)
    rect(slide, Inches(11.4), 0, Inches(1.933), Inches(0.12), TEAL)
    _, tf = textbox(slide, LEFT, Inches(7.0), Inches(6), Inches(0.3))
    runs(tf.paragraphs[0], FOOTER, 11, MUTED)
    pill = rect(slide, Inches(12.0), Inches(6.93), Inches(0.5), Inches(0.32), INK, MSO_SHAPE.ROUNDED_RECTANGLE)
    ptf = pill.text_frame
    ptf.margin_left = ptf.margin_right = ptf.margin_top = ptf.margin_bottom = 0
    ptf.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = ptf.paragraphs[0]
    p.alignment = PP_ALIGN.CENTER
    runs(p, str(number), 11, WHITE)
    p.runs[0].font.bold = True


def content_slide(slide, md, cls, number):
    chrome(slide, number)
    y = Inches(0.55)
    # Marp split layout: ![bg right:42% contain](img) puts the image in the right part, text narrows to the left
    split = re.search(r"!\[bg right:(\d+)%[^\]]*\]\((.+?)\)", md)
    cw = CONTENT_W
    if split:
        share = int(split.group(1)) / 100
        box_x, box_w = int(W * (1 - share)), int(W * share)
        cw = box_x - LEFT - Inches(0.4)
        path = HERE / split.group(2)
        iw, ih = Image.open(path).size
        pad = Inches(0.3)
        scale = min((box_w - 2 * pad) / iw, (H - 2 * pad) / ih)
        w, h = int(iw * scale), int(ih * scale)
        rect(slide, box_x, 0, box_w, H, WHITE)
        slide.shapes.add_picture(str(path), box_x + (box_w - w) // 2, (H - h) // 2, w, h)
        md = md.replace(split.group(0), "")
    prev = None
    for kind, payload in blocks(md):
        if kind == "h1":
            rect(slide, LEFT, y, Inches(0.75), Inches(0.07), TEAL)
            size = 32 if line_count(payload, 32, cw, "bold") == 1 else 28
            h = text_height(line_count(payload, size, cw, "bold"), size)
            _, tf = textbox(slide, LEFT, y + Inches(0.2), cw, h)
            runs(tf.paragraphs[0], payload, size, INK)
            for r in tf.paragraphs[0].runs:
                r.font.bold = True
            y += Inches(0.2) + h + Inches(0.45)
        elif kind in ("ul", "ol"):
            size = 18 if kind == "ol" else (20 if len(payload) <= 5 else 18)
            step = Inches(0.47 if size == 20 else 0.44)
            for n, item in enumerate(payload, 1):
                if kind == "ol":
                    dot = rect(slide, LEFT, y + Inches(0.03), Inches(0.32), Inches(0.32), INK, MSO_SHAPE.OVAL)
                    dtf = dot.text_frame
                    dtf.margin_left = dtf.margin_right = dtf.margin_top = dtf.margin_bottom = 0
                    dtf.vertical_anchor = MSO_ANCHOR.MIDDLE
                    dtf.paragraphs[0].alignment = PP_ALIGN.CENTER
                    runs(dtf.paragraphs[0], str(n), 12, WHITE)
                else:
                    rect(slide, LEFT + Inches(0.03), y + Inches(0.12), Inches(0.13), Inches(0.13), TEAL,
                         MSO_SHAPE.ROUNDED_RECTANGLE)
                indent = Inches(0.5 if kind == "ol" else 0.38)
                lines = line_count(item, size, cw - indent)
                _, tf = textbox(slide, LEFT + indent, y, cw - indent, text_height(lines, size))
                runs(tf.paragraphs[0], item, size, TEXT, bold_color=TEAL_DARK)
                y += step + text_height(lines - 1, size)
            y += Inches(0.1)
        elif kind == "p" and prev in ("ul", "ol", "table"):
            h = max(Inches(0.62), text_height(line_count(payload, 19, cw - Inches(0.5)), 19) + Inches(0.3))
            rect(slide, LEFT, y + Inches(0.1), cw, h, TEAL_SOFT)
            rect(slide, LEFT, y + Inches(0.1), Inches(0.08), h, TEAL)
            _, tf = textbox(slide, LEFT + Inches(0.3), y + Inches(0.1), cw - Inches(0.5), h)
            tf.vertical_anchor = MSO_ANCHOR.MIDDLE
            runs(tf.paragraphs[0], payload, 19, INK, bold_color=TEAL_DARK)
            y += h + Inches(0.3)
        elif kind == "p":
            centered = cls == "diagram"
            caption = prev == "code"
            size = 13 if caption else 20
            text = payload.replace("\n", " ")
            h = text_height(line_count(text, size, cw), size)
            _, tf = textbox(slide, LEFT, y, cw, h)
            para = tf.paragraphs[0]
            if centered:
                para.alignment = PP_ALIGN.CENTER
            runs(para, text, size, MUTED if caption else INK, bold_color=TEAL_DARK)
            y += h + Inches(0.17)
        elif kind == "code":
            n = payload.count("\n") + 1
            size = 11 if n > 18 else (12 if n > 16 else 14)
            # shrink until the widest line fits the card (long records, run output)
            widest = max(payload.split("\n"), key=len)
            while size > 9 and text_width(widest, size, "mono") > (cw - Inches(0.7)) / 12700:
                size -= 1
            h = Inches(0.23 * n * size / 12 + 0.45)
            rect(slide, LEFT, y, cw, h, CODE_BG, MSO_SHAPE.ROUNDED_RECTANGLE).adjustments[0] = 0.04
            _, tf = textbox(slide, LEFT + Inches(0.35), y + Inches(0.2), cw - Inches(0.7), h - Inches(0.4))
            for k, line in enumerate(payload.split("\n")):
                para = tf.paragraphs[0] if k == 0 else tf.add_paragraph()
                r = para.add_run()
                r.text = line or " "
                r.font.name, r.font.size, r.font.color.rgb = "Courier New", Pt(size), CODE_FG
            y += h + Inches(0.12)
        elif kind == "table":
            rows, cols = len(payload), len(payload[0])
            # column widths proportional to the widest cell, rows as tall as their longest wrapped cell
            widest = [max(text_width(plain(row[c]), 15, "bold") for row in payload) + 30 for c in range(cols)]
            widths = [int(cw * w / sum(widest)) for w in widest]
            widths[-1] = cw - sum(widths[:-1])
            heights = [max(Inches(0.4), text_height(max(
                line_count(v, 15, widths[c] - Inches(0.36), "bold" if r == 0 or c == 0 else "regular")
                for c, v in enumerate(row)), 15) + Inches(0.12)) for r, row in enumerate(payload)]
            shape = slide.shapes.add_table(rows, cols, LEFT, y, cw, Emu(sum(heights)))
            table = shape.table
            for c, w in enumerate(widths):
                table.columns[c].width = w
            for r, row in enumerate(payload):
                table.rows[r].height = heights[r]
                for c, value in enumerate(row):
                    cell = table.cell(r, c)
                    cell.fill.solid()
                    cell.fill.fore_color.rgb = INK if r == 0 else (ZEBRA if r % 2 == 0 else WHITE)
                    cell.margin_left = cell.margin_right = Inches(0.18)
                    cell.margin_top = cell.margin_bottom = Inches(0.04)
                    cell.vertical_anchor = MSO_ANCHOR.MIDDLE
                    para = cell.text_frame.paragraphs[0]
                    color = WHITE if r == 0 else (INK if c == 0 else TEXT)
                    runs(para, value, 15, color)
                    if r == 0 or c == 0:
                        for run in para.runs:
                            run.font.bold = True
            y += sum(heights) + Inches(0.1)
        elif kind == "img":
            path = HERE / payload
            iw, ih = Image.open(path).size
            max_w, max_h = cw, Inches(7.5 - 0.95) - y - Inches(0.9 if cls == "diagram" else 0.6)
            scale = min(max_w / iw, max_h / ih)
            w, h = int(iw * scale), int(ih * scale)
            x = int((W - w) / 2)
            card = rect(slide, x - Inches(0.15), y - Inches(0.1), w + Inches(0.3), h + Inches(0.2), WHITE,
                        MSO_SHAPE.ROUNDED_RECTANGLE)
            card.adjustments[0] = 0.04
            card.line.color.rgb = RGBColor(0xE2, 0xE8, 0xF0)
            slide.shapes.add_picture(str(path), x, y, w, h)
            y += h + Inches(0.3)
        prev = kind
    if y > BOTTOM + Inches(0.3):
        print(f"WARN slide {number}: content ends at {y / 914400:.2f}in, below the footer; split the slide")


def fix_notes_master(path: Path) -> None:
    """Keynote rejects python-pptx files with notes unless presentation.xml lists the notes master."""
    tmp = path.with_suffix(".tmp")
    with zipfile.ZipFile(path) as src, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as dst:
        rels = src.read("ppt/_rels/presentation.xml.rels").decode()
        rid = re.search(r'Id="(rId\d+)"[^>]*Target="notesMasters/', rels) or re.search(
            r'Target="notesMasters/[^"]*"[^>]*Id="(rId\d+)"', rels)
        for item in src.infolist():
            data = src.read(item.filename)
            if item.filename == "ppt/presentation.xml" and rid and b"notesMasterIdLst" not in data:
                tag = f'<p:notesMasterIdLst><p:notesMasterId r:id="{rid.group(1)}"/></p:notesMasterIdLst>'
                data = data.replace(b"</p:sldMasterIdLst>", b"</p:sldMasterIdLst>" + tag.encode())
            dst.writestr(item, data)
    shutil.move(tmp, path)


def main():
    prs = Presentation()
    prs.slide_width, prs.slide_height = W, H
    blank = prs.slide_layouts[6]
    for number, s in enumerate(parse(SRC.read_text()), 1):
        slide = prs.slides.add_slide(blank)
        if s["cls"] == "lead":
            lead_slide(slide, s["md"])
        else:
            content_slide(slide, s["md"], s["cls"], number)
        if s["notes"]:
            slide.notes_slide.notes_text_frame.text = s["notes"]
    prs.save(OUT)
    fix_notes_master(OUT)
    print(f"{OUT.name}: {len(prs.slides)} slides")


if __name__ == "__main__":
    main()
