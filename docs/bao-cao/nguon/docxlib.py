"""Hàm dựng file Word dùng chung cho báo cáo và kịch bản demo (python-docx)."""
import re

from docx import Document
from docx.enum.section import WD_ORIENT
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

NAVY = RGBColor(0x0B, 0x3A, 0x6E)
RED = RGBColor(0xB5, 0x22, 0x3A)
BODY_FONT = "Times New Roman"
CODE_FONT = "Consolas"


def _set_font(run_or_style, name):
    run_or_style.font.name = name
    rpr = run_or_style.element.get_or_add_rPr() if hasattr(run_or_style.element, "get_or_add_rPr") else run_or_style._element.get_or_add_rPr()
    fonts = rpr.find(qn("w:rFonts"))
    if fonts is None:
        fonts = OxmlElement("w:rFonts")
        rpr.append(fonts)
    for attr in ("w:ascii", "w:hAnsi", "w:cs", "w:eastAsia"):
        fonts.set(qn(attr), name)


def _shade(cell, hex_fill):
    tcpr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), hex_fill)
    tcpr.append(shd)


def _para_shade(paragraph, hex_fill):
    ppr = paragraph._p.get_or_add_pPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), hex_fill)
    ppr.append(shd)


def _field(paragraph, instr, placeholder=""):
    run = paragraph.add_run()
    begin = OxmlElement("w:fldChar")
    begin.set(qn("w:fldCharType"), "begin")
    run._r.append(begin)
    run2 = paragraph.add_run()
    text = OxmlElement("w:instrText")
    text.set(qn("xml:space"), "preserve")
    text.text = instr
    run2._r.append(text)
    run3 = paragraph.add_run()
    sep = OxmlElement("w:fldChar")
    sep.set(qn("w:fldCharType"), "separate")
    run3._r.append(sep)
    paragraph.add_run(placeholder)
    run4 = paragraph.add_run()
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    run4._r.append(end)


INLINE = re.compile(r"(`[^`]+`|\*\*[^*]+\*\*)")


class Doc:
    def __init__(self, title_for_header, landscape=False, body_size=12):
        self.d = Document()
        self.body_size = body_size
        sec = self.d.sections[0]
        sec.page_width, sec.page_height = Cm(21), Cm(29.7)
        if landscape:
            sec.orientation = WD_ORIENT.LANDSCAPE
            sec.page_width, sec.page_height = Cm(29.7), Cm(21)
        sec.left_margin = Cm(2.5) if not landscape else Cm(1.8)
        sec.right_margin = Cm(2.0) if not landscape else Cm(1.8)
        sec.top_margin = Cm(2.0) if not landscape else Cm(1.5)
        sec.bottom_margin = Cm(2.0) if not landscape else Cm(1.5)
        self.width_cm = (sec.page_width - sec.left_margin - sec.right_margin) / 360000
        styles = self.d.styles
        normal = styles["Normal"]
        _set_font(normal, BODY_FONT)
        normal.font.size = Pt(body_size)
        normal.paragraph_format.space_after = Pt(4)
        normal.paragraph_format.line_spacing = 1.15
        for level, size in ((1, 16), (2, 13.5), (3, 12)):
            st = styles[f"Heading {level}"]
            _set_font(st, BODY_FONT)
            st.font.size = Pt(size)
            st.font.bold = True
            st.font.italic = False
            st.font.color.rgb = NAVY
            st.paragraph_format.space_before = Pt(14 if level == 1 else 10)
            st.paragraph_format.space_after = Pt(6 if level == 1 else 4)
            st.paragraph_format.keep_with_next = True
        for name in ("List Bullet", "List Number"):
            _set_font(styles[name], BODY_FONT)
            styles[name].font.size = Pt(body_size)
        # header / footer
        hp = sec.header.paragraphs[0]
        hp.text = title_for_header
        hp.alignment = WD_ALIGN_PARAGRAPH.RIGHT
        for r in hp.runs:
            r.font.size = Pt(9)
            r.font.color.rgb = RGBColor(0x66, 0x66, 0x66)
        fp = sec.footer.paragraphs[0]
        fp.alignment = WD_ALIGN_PARAGRAPH.CENTER
        _field(fp, "PAGE", "1")
        self.figure_no = 0
        self.table_no = 0

    # ---------- text ----------
    def runs(self, paragraph, text, size=None, color=None, bold=False):
        for part in INLINE.split(text):
            if not part:
                continue
            if part.startswith("`") and part.endswith("`"):
                r = paragraph.add_run(part[1:-1])
                _set_font(r, CODE_FONT)
                r.font.size = Pt((size or self.body_size) - 1.5)
                r.font.color.rgb = RGBColor(0x8A, 0x1C, 0x2E) if color is None else color
                r.bold = bold
            elif part.startswith("**") and part.endswith("**"):
                r = paragraph.add_run(part[2:-2])
                r.bold = True
                if size:
                    r.font.size = Pt(size)
                if color is not None:
                    r.font.color.rgb = color
            else:
                r = paragraph.add_run(part)
                r.bold = bold
                if size:
                    r.font.size = Pt(size)
                if color is not None:
                    r.font.color.rgb = color
        return paragraph

    def h(self, level, text):
        return self.d.add_heading(text, level)

    def p(self, text, align=None, size=None, italic=False, after=None, bold=False, color=None):
        para = self.d.add_paragraph()
        self.runs(para, text, size=size, bold=bold, color=color)
        if italic:
            for r in para.runs:
                r.italic = True
        if align == "center":
            para.alignment = WD_ALIGN_PARAGRAPH.CENTER
        elif align == "justify":
            para.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
        if after is not None:
            para.paragraph_format.space_after = Pt(after)
        return para

    def bullets(self, items, style="List Bullet"):
        for it in items:
            para = self.d.add_paragraph(style=style)
            self.runs(para, it)
            para.paragraph_format.space_after = Pt(2)

    def numbered(self, items):
        for i, it in enumerate(items, 1):
            para = self.d.add_paragraph()
            para.paragraph_format.left_indent = Cm(0.8)
            para.paragraph_format.first_line_indent = Cm(-0.6)
            para.paragraph_format.space_after = Pt(2)
            self.runs(para, f"{i}. " + it)

    def code(self, lines, size=8.5):
        for i, line in enumerate(lines):
            para = self.d.add_paragraph()
            r = para.add_run(line if line else " ")
            _set_font(r, CODE_FONT)
            r.font.size = Pt(size)
            pf = para.paragraph_format
            pf.space_after = Pt(0)
            pf.space_before = Pt(0)
            pf.line_spacing = 1.0
            pf.left_indent = Cm(0.3)
            pf.keep_with_next = i < len(lines) - 1 and len(lines) < 25
            _para_shade(para, "F2F5F9")
        self.d.add_paragraph().paragraph_format.space_after = Pt(2)

    def page_break(self):
        para = self.d.add_paragraph()
        para.add_run().add_break(WD_BREAK.PAGE)

    def toc(self):
        para = self.d.add_paragraph()
        _field(para, 'TOC \\o "1-2" \\h \\z \\u', "Mục lục sẽ hiện khi cập nhật trường (F9).")

    def caption(self, text, kind="Hình"):
        if kind == "Hình":
            self.figure_no += 1
            label = f"Hình {self.figure_no}. "
        else:
            self.table_no += 1
            label = f"Bảng {self.table_no}. "
        para = self.d.add_paragraph()
        r = para.add_run(label)
        r.bold = True
        r.font.size = Pt(10)
        self.runs(para, text, size=10)
        for r2 in para.runs[1:]:
            r2.italic = True
        para.alignment = WD_ALIGN_PARAGRAPH.CENTER
        para.paragraph_format.space_after = Pt(8)
        return para

    def image(self, path, width_cm, caption=None, max_h_cm=21.0):
        from PIL import Image
        with Image.open(path) as im:
            ratio = im.height / im.width
        w = min(width_cm, self.width_cm, max_h_cm / ratio)
        para = self.d.add_paragraph()
        para.alignment = WD_ALIGN_PARAGRAPH.CENTER
        para.add_run().add_picture(str(path), width=Cm(w))
        para.paragraph_format.keep_with_next = True
        if caption:
            self.caption(caption)

    # ---------- tables ----------
    def table(self, headers, rows, widths, size=9.5, caption=None, header_fill="0B3A6E", first_col_bold=False,
              zebra=True):
        total = sum(widths)
        scale = self.width_cm / total if total > self.width_cm else 1.0
        widths = [w * scale for w in widths]
        if caption:
            cap = self.caption(caption, kind="Bảng")
            cap.paragraph_format.keep_with_next = True
        t = self.d.add_table(rows=1 + len(rows), cols=len(headers))
        t.style = "Table Grid"
        t.alignment = WD_TABLE_ALIGNMENT.CENTER
        t.autofit = False
        for ci, w in enumerate(widths):
            for cell in t.columns[ci].cells:
                cell.width = Cm(w)
        hdr = t.rows[0]
        trpr = hdr._tr.get_or_add_trPr()
        rh = OxmlElement("w:tblHeader")
        rh.set(qn("w:val"), "true")
        trpr.append(rh)
        for ci, text in enumerate(headers):
            cell = hdr.cells[ci]
            _shade(cell, header_fill)
            cell.paragraphs[0].text = ""
            self.runs(cell.paragraphs[0], text, size=size, color=RGBColor(0xFF, 0xFF, 0xFF), bold=True)
            cell.paragraphs[0].paragraph_format.keep_with_next = True
        for ri, row in enumerate(rows, 1):
            tr = t.rows[ri]
            cant = OxmlElement("w:cantSplit")
            cant.set(qn("w:val"), "true")
            tr._tr.get_or_add_trPr().append(cant)
            for ci, text in enumerate(row):
                cell = tr.cells[ci]
                if zebra and ri % 2 == 0:
                    _shade(cell, "F2F5F9")
                parts = str(text).split("\n")
                cell.paragraphs[0].text = ""
                for pi, part in enumerate(parts):
                    para = cell.paragraphs[0] if pi == 0 else cell.add_paragraph()
                    para.paragraph_format.space_after = Pt(1)
                    para.paragraph_format.line_spacing = 1.0
                    self.runs(para, part, size=size, bold=(first_col_bold and ci == 0))
        self.d.add_paragraph().paragraph_format.space_after = Pt(2)
        return t

    def card(self, title, rows, key_width=4.6, size=9.5):
        """Bảng hai cột mô tả một message: tiêu đề + các dòng (nhãn, nội dung)."""
        t = self.d.add_table(rows=1 + len(rows), cols=2)
        t.style = "Table Grid"
        t.alignment = WD_TABLE_ALIGNMENT.CENTER
        t.autofit = False
        widths = (key_width, self.width_cm - key_width)
        for ci, w in enumerate(widths):
            for cell in t.columns[ci].cells:
                cell.width = Cm(w)
        top = t.rows[0].cells[0].merge(t.rows[0].cells[1])
        _shade(top, "0B3A6E")
        top.paragraphs[0].text = ""
        self.runs(top.paragraphs[0], title, size=size + 0.5, color=RGBColor(0xFF, 0xFF, 0xFF), bold=True)
        for ri, (key, value) in enumerate(rows, 1):
            kc, vc = t.rows[ri].cells
            _shade(kc, "DFE7F1")
            kc.paragraphs[0].text = ""
            self.runs(kc.paragraphs[0], key, size=size, bold=True)
            vc.paragraphs[0].text = ""
            for pi, part in enumerate(str(value).split("\n")):
                para = vc.paragraphs[0] if pi == 0 else vc.add_paragraph()
                para.paragraph_format.space_after = Pt(1)
                para.paragraph_format.line_spacing = 1.0
                self.runs(para, part, size=size)
            cant = OxmlElement("w:cantSplit")
            cant.set(qn("w:val"), "true")
            t.rows[ri]._tr.get_or_add_trPr().append(cant)
        # giữ cả thẻ trên một trang (thẻ ngắn hơn một trang)
        for row in t.rows[:-1]:
            for cell in row.cells:
                for para in cell.paragraphs:
                    para.paragraph_format.keep_with_next = True
        self.d.add_paragraph().paragraph_format.space_after = Pt(4)
        return t

    def landscape_section(self):
        """Các phần sau đó in khổ ngang (A4 ngang)."""
        from docx.enum.section import WD_SECTION
        sec = self.d.add_section(WD_SECTION.NEW_PAGE)
        sec.orientation = WD_ORIENT.LANDSCAPE
        sec.page_width, sec.page_height = Cm(29.7), Cm(21)
        sec.left_margin = sec.right_margin = Cm(1.8)
        sec.top_margin = sec.bottom_margin = Cm(1.5)
        self.width_cm = (sec.page_width - sec.left_margin - sec.right_margin) / 360000

    def save(self, path):
        self.d.save(str(path))
