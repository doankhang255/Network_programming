"""Sinh kịch bản demo in riêng khổ ngang (Kich-ban-demo-Online-Chess.docx) từ dữ liệu trong kich_ban.py.

Chạy từ thư mục gốc repo:  python docs/bao-cao/nguon/build_kich_ban.py   (cần: pip install python-docx)

Báo cáo spec không còn sinh từ đây: nguồn của nó là docs/bao-cao/Bao-cao-spec-Online-Chess.qmd (quarto render).
Chương 5 của báo cáo chép cùng nội dung với kich_ban.py, nên sửa kịch bản thì sửa cả hai chỗ.
"""
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

import kich_ban as kb  # noqa: E402
from docxlib import NAVY, Doc  # noqa: E402

OUT = HERE.parent


MSG = re.compile(r"(?<![`\w|])([A-Z][A-Z0-9_]{3,}(?:\|[^\s,;()`]*)*)")


def codify(text):
    if "`" in text:
        return text
    return MSG.sub(lambda m: "`" + m.group(1) + "`", text)


def demo_steps(doc, size=8.5):
    rows = []
    for t, title, machine, actions, expected, logs in kb.STEPS:
        rows.append((f"**{t}**\n{machine}", f"**{title}**\n" + "\n".join("– " + a for a in actions),
                     "\n".join("– " + codify(e) for e in expected),
                     "\n".join(f"`{l}`" for l in logs)))
    return rows


def build_demo():
    doc = Doc("Online Chess – Kịch bản demo", landscape=True, body_size=11)
    doc.p("KỊCH BẢN DEMO – ONLINE CHESS (tối đa 25 phút)", align="center", size=16, bold=True, color=NAVY, after=2)
    doc.p(f"Server: Máy 1 · Client: Máy 1 và Máy 2 qua Wi-Fi · Lệnh server: `{kb.SERVER_CMD}`", align="center", size=10, after=8)
    doc.table(["Máy", "Mạng", "Chạy gì"], kb.MACHINES, [5.0, 6.5, 14.5], size=9.5)
    doc.table(["Tài khoản", "Mật khẩu", "Id", "Rating đầu", "Dùng ở"], kb.ACCOUNTS, [3.5, 3.0, 3.0, 3.0, 13.5], size=9.5)
    doc.h(2, "Chuẩn bị trước giờ trình bày")
    doc.numbered(kb.PREPARE)
    doc.page_break()
    doc.h(2, "Các bước")
    doc.table(["Thời gian · máy", "Bước và thao tác", "Kết quả mong đợi", "Log server cần chỉ"], demo_steps(doc),
              [3.2, 8.8, 7.5, 6.6], size=8.5)
    doc.h(2, "Chức năng tính điểm và bước demo tương ứng")
    doc.table(["Chức năng", "Bước"], kb.COVERAGE, [20.0, 6.0], size=9.5)
    doc.h(2, "Dự phòng")
    doc.bullets(kb.BACKUP)
    path = OUT / "Kich-ban-demo-Online-Chess.docx"
    doc.save(path)
    return path


if __name__ == "__main__":
    print("wrote", build_demo())
