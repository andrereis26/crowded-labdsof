# ADR 0024: Tesseract for reading ticket pictures

- Status: accepted
- Date: 2026-12-13
- Deciders: Crowded team
- Amends: [ADR 0020](0020-groq-for-ticket-extraction.md) (where the ticket's text comes from, for a picture)

## Context

A participant who has no PDF imports a screenshot or a photo of the ticket (FR-082). Core decodes its QR code without AI (FR-070) and needs the ticket's text for the extraction of ADR 0020. A picture holds the QR code, which is the entry code, and the participant's personal data as pixels, so it cannot go to Groq or to any other external service (SR-004, SR-018). The text has to be read from the picture on Crowded's own machine, by OCR, and then follows the path of a PDF's text: personal data and entry codes removed, the schema check, and the typed event code as the fallback.

The VM has 4 GB, and the limits of the Swarm services already add up to about 2.5 GB.

## Options considered

Both candidates are Apache-2.0 and read Portuguese. They were run on 120 synthetic pictures made from the 30 tickets of [evaluation/ticket-extraction/](../../../evaluation/ticket-extraction/README.md): a clean screenshot, a photo turned by 5 to 7 degrees with noise and JPEG compression, a cropped one, and a small blurred one. The figure is the number of pictures where the expected event code was in the text read, out of 27 that print one in the visible part. Each ran with one CPU.

| Method | Clean / angled / blurred | Time per picture (median / max) | Peak memory | Image |
|---|---|---|---|---|
| **Tesseract 5.5**, `por` | 27 / 13 / 5 | 2.8 / 6.5 s | 59 MB | +99 MB in a test image, a few MB in Core's |
| PaddleOCR, PP-OCRv5 mobile, Latin, through RapidOCR | 27 / 26 / 23 | 5.1 / 11 s | 473 MB | 533 MB with Python |
| PaddleOCR, PP-OCRv6 small, through RapidOCR | 27 / 27 / 21 | 5.0 / 10 s | 461 MB | 533 MB with Python |

PaddleOCR reads photos at an angle and blurred ones far better, but it needs a Python service of its own with a limit of about 600 MB. Tesseract needs no service and holds its memory only while it reads. A blurred picture rarely gets to OCR: Core refuses a picture whose QR code it cannot read before it reads the text, and a QR code goes unreadable before the text does. The pictures were drawn, not photographed, and Tesseract ran without preparing the picture, so the gap may be smaller on real tickets.

## Decision

- **Tesseract reads the text of ticket pictures**, from the program installed in Core's image (`tesseract-ocr` and `tesseract-ocr-data-por`). The adapter `TesseractImageTextReader` starts it for each picture, gives it the picture through its standard input and reads the text from its standard output, so nothing touches the disk and no Java library is added. It runs with one thread, at most two pictures at a time, and gives up after 15 seconds (`crowded.ocr.timeout`), within the 30 seconds of every import (NFR-009).
- Core accepts PNG and JPEG, decided by the file's first bytes and not by its name, up to 10 MB and 16 million pixels. A picture without a readable QR code is refused with `QR_CODE_NOT_FOUND`, like a PDF, and OCR does not run on it.
- A large picture is decoded at no more than 6 million pixels, at most two at a time, and Tesseract gets it turned upright as its EXIF orientation says and shrunk to 2,000 pixels on its longest side, so a phone photo takes about as long and as much memory as the pictures measured.
- If Tesseract is missing, busy, too slow or fails, the text is empty: the QR code is kept, the AI finds no event code and the participant types it (NFR-006). Latency and outcome are measured per reading (`crowded.tickets.ocr`, with the outcome as a tag).
- Core's memory limit goes from 640 MB to 768 MB for the two processes of Tesseract, each measured at under 60 MB on a 1080-pixel picture. The JVM heap stays at 480 MB (`-XX:MaxRAMPercentage=62.5` for Core), so the new memory is not taken by the heap.
- PaddleOCR stays the alternative. If the AI evaluation (#72) shows real photos read much worse than the synthetic ones, it can replace Tesseract behind the same `ImageTextReader` port, as a service of its own.

## Consequences

- Core's image grows by a few megabytes, and the VM's committed memory by 128 MB.
- Photos taken at an angle or out of focus are read worse than screenshots, so more of them end with the participant typing the event code. The QR code and the entry code do not depend on OCR.
- The evaluation dataset has pictures of the tickets, made by `make_images.py` in the evaluation folder, and the OCR figures above are kept there to be repeated before changing the engine.
