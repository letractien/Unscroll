"""Prints the text of a lesson PDF, page by page: python tools/extract_pdf.py "<file>.pdf" (needs pypdf).

Pictures are not extracted: read the activity and exercise pages themselves as well.
"""
import sys

from pypdf import PdfReader

sys.stdout.reconfigure(encoding="utf-8")
for number, page in enumerate(PdfReader(sys.argv[1]).pages, 1):
    print(f"--- page {number}")
    print(page.extract_text() or "")
