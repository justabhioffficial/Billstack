import sys
import os
import json
import re
import traceback

# Ensure UTF-8 stdout on Windows so currency symbols (₹, €, £) never fail JSON serialization
try:
    sys.stdout.reconfigure(encoding='utf-8')
except Exception:
    pass


class SuppressStderr:
    def __enter__(self):
        self._err = sys.stderr
        sys.stderr = open(os.devnull, 'w', encoding='utf-8')

    def __exit__(self, exc_type, exc_val, exc_tb):
        try:
            sys.stderr.close()
        except Exception:
            pass
        sys.stderr = self._err


UI_CHROME_NOISE = {
    "original receipt document",
    "extracted information",
    "save receipt changes",
    "full file",
    "expense category",
    "payment mode",
    "expense classification",
}


def clean_pdf_text(text):
    if not text:
        return []
    lines = []
    for raw in text.splitlines():
        line = re.sub(r'[ \t]+', ' ', raw).strip()
        if line and line.lower() not in UI_CHROME_NOISE:
            lines.append(line)
    return lines


def extract_from_pdf_direct(file_path):
    """Extract text directly from digital PDFs using pypdfium2 (preferred) then PyPDF2."""
    # 1. Try pypdfium2 textpage (much cleaner spacing & column ordering than PyPDF2)
    try:
        import pypdfium2
        pdf = pypdfium2.PdfDocument(file_path)
        all_lines = []
        max_pages = min(len(pdf), 5)
        for i in range(max_pages):
            page = pdf[i]
            textpage = page.get_textpage()
            text = textpage.get_text_range()
            all_lines.extend(clean_pdf_text(text))
            textpage.close()
            page.close()
        pdf.close()

        full_text = "\n".join(all_lines)
        alnum_count = sum(1 for c in full_text if c.isalnum())
        if alnum_count >= 25 and len(all_lines) >= 2:
            return {
                "status": "SUCCESS",
                "ocrEngine": "pypdfium2 Direct PDF Extraction",
                "extractedText": full_text,
                "confidence": 98.0,
                "lines": all_lines,
            }
    except Exception:
        pass

    # 2. Fallback to PyPDF2
    try:
        import PyPDF2
        reader = PyPDF2.PdfReader(file_path)
        all_lines = []
        for page in reader.pages[:5]:
            t = page.extract_text()
            if t:
                all_lines.extend(clean_pdf_text(t))
        full_text = "\n".join(all_lines)
        alnum_count = sum(1 for c in full_text if c.isalnum())
        if alnum_count >= 25 and len(all_lines) >= 2:
            return {
                "status": "SUCCESS",
                "ocrEngine": "PyPDF2 Direct Extraction",
                "extractedText": full_text,
                "confidence": 96.0,
                "lines": all_lines,
            }
    except Exception:
        pass

    return None


def extract_pdf_page_images(file_path, max_pages=2):
    paths = []
    try:
        import pypdfium2
        pdf = pypdfium2.PdfDocument(file_path)
        for idx in range(min(len(pdf), max_pages)):
            page = pdf[idx]
            pil_image = page.render(scale=3.0).to_pil()
            temp_img_path = f"{file_path}_page{idx}.png"
            pil_image.save(temp_img_path)
            paths.append(temp_img_path)
            page.close()
        pdf.close()
    except Exception:
        pass
    return paths


def smart_resize(img, min_side=1200, max_side=2200):
    import cv2
    h, w = img.shape[:2]
    longest = max(h, w)
    if longest > max_side:
        scale = max_side / float(longest)
        return cv2.resize(img, (int(w * scale), int(h * scale)), interpolation=cv2.INTER_AREA)
    if longest < min_side and longest > 0:
        scale = min(2.4, min_side / float(longest))
        return cv2.resize(img, (int(w * scale), int(h * scale)), interpolation=cv2.INTER_CUBIC)
    return img


def deskew_image(gray):
    import cv2
    import numpy as np
    try:
        edges = cv2.Canny(gray, 50, 150, apertureSize=3)
        lines = cv2.HoughLinesP(edges, 1, np.pi / 180, 120, minLineLength=80, maxLineGap=10)
        if lines is None:
            return gray
        angles = []
        for l in lines[:80]:
            x1, y1, x2, y2 = l[0]
            dx = x2 - x1
            dy = y2 - y1
            if abs(dx) > 40:
                angle = np.degrees(np.arctan2(dy, dx))
                if -12.0 < angle < 12.0:
                    angles.append(angle)
        if not angles:
            return gray
        median_angle = float(np.median(angles))
        if abs(median_angle) < 0.5:
            return gray
        h, w = gray.shape[:2]
        center = (w // 2, h // 2)
        matrix = cv2.getRotationMatrix2D(center, median_angle, 1.0)
        return cv2.warpAffine(gray, matrix, (w, h), flags=cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE)
    except Exception:
        return gray


def preprocess_for_ocr(img):
    """Denoise, deskew, boost local contrast (CLAHE), and apply mild unsharp mask."""
    import cv2
    import numpy as np

    resized = smart_resize(img)
    gray = cv2.cvtColor(resized, cv2.COLOR_BGR2GRAY)
    gray = deskew_image(gray)
    denoised = cv2.fastNlMeansDenoising(gray, None, h=7, templateWindowSize=7, searchWindowSize=21)
    clahe = cv2.createCLAHE(clipLimit=2.5, tileGridSize=(8, 8))
    enhanced = clahe.apply(denoised)
    blur = cv2.GaussianBlur(enhanced, (0, 0), 1.2)
    sharpened = cv2.addWeighted(enhanced, 1.45, blur, -0.45, 0)
    return resized, sharpened


def group_boxes_into_rows(results):
    """Group EasyOCR (box, text, conf) items into visual rows sorted top-to-bottom, left-to-right."""
    items = []
    for box, text, conf in results:
        if not text or not text.strip() or conf < 0.15:
            continue
        clean = text.strip()
        if clean.lower() in UI_CHROME_NOISE:
            continue
        ys = [pt[1] for pt in box]
        xs = [pt[0] for pt in box]
        y_center = (min(ys) + max(ys)) / 2.0
        x_left = min(xs)
        height = max(10.0, max(ys) - min(ys))
        items.append((y_center, x_left, height, clean, float(conf)))

    if not items:
        return [], 0.0

    # Sort top-to-bottom first
    items.sort(key=lambda t: t[0])

    rows = []
    for item in items:
        yc, xl, h, text, conf = item
        placed = False
        for row in rows:
            ref_y = row["y"]
            tol = max(h, row["h"]) * 0.55
            if abs(yc - ref_y) <= tol:
                row["items"].append((xl, text, conf))
                n = len(row["items"])
                row["y"] = (ref_y * (n - 1) + yc) / n
                row["h"] = max(row["h"], h)
                placed = True
                break
        if not placed:
            rows.append({"y": yc, "h": h, "items": [(xl, text, conf)]})

    lines = []
    confs = []
    for row in rows:
        row["items"].sort(key=lambda t: t[0])
        line_text = " ".join(t[1] for t in row["items"]).strip()
        line_text = re.sub(r'[ \t]{2,}', ' ', line_text)
        if line_text:
            lines.append(line_text)
            confs.extend(t[2] * 100.0 for t in row["items"])

    avg_conf = (sum(confs) / len(confs)) if confs else 0.0
    return lines, avg_conf


def score_ocr_pass(lines, avg_conf):
    """Score a pass using confidence, readable alphanumeric characters, and invoice keyword hits."""
    text = "\n".join(lines)
    alnum = sum(1 for c in text if c.isalnum())
    keyword_hits = len(re.findall(
        r'(?i)\b(total|grand|subtotal|gst|cgst|sgst|igst|tax|invoice|receipt|bill|date|amount|rs|inr|upi|card|cash)\b',
        text
    ))
    return (avg_conf * 0.8) + min(alnum, 600) * 0.04 + (keyword_hits * 4.0)


def run_image_ocr(image_path):
    result_data = {
        "status": "ERROR",
        "ocrEngine": "Multi-Pass OpenCV + EasyOCR Row-Layout Engine",
        "extractedText": "",
        "confidence": 0.0,
        "lines": [],
    }

    if not os.path.exists(image_path):
        result_data["error"] = f"File not found: {image_path}"
        return result_data

    try:
        import cv2
        import easyocr

        img = cv2.imread(image_path)
        if img is None:
            result_data["error"] = "Unable to decode image file"
            return result_data

        resized, enhanced = preprocess_for_ocr(img)

        with SuppressStderr():
            reader = easyocr.Reader(['en'], gpu=False, verbose=False)
            raw_r1 = reader.readtext(resized, detail=1, paragraph=False)
            lines1, conf1 = group_boxes_into_rows(raw_r1)
            score1 = score_ocr_pass(lines1, conf1)

            raw_r2 = reader.readtext(enhanced, detail=1, paragraph=False)
            lines2, conf2 = group_boxes_into_rows(raw_r2)
            score2 = score_ocr_pass(lines2, conf2)

        # Pick the cleaner, higher-scoring full-row layout pass (prevents garbled duplicate lines)
        if score2 >= score1:
            best_lines, best_conf = lines2, conf2
            secondary_lines = lines1
        else:
            best_lines, best_conf = lines1, conf1
            secondary_lines = lines2

        # Only append genuinely missing high-signal lines (e.g., totals/dates/GST missed by primary pass)
        best_lower = {l.lower() for l in best_lines}
        merged_lines = list(best_lines)
        for sec in secondary_lines:
            low = sec.lower()
            if low not in best_lower and not any(low in existing for existing in best_lower):
                if re.search(r'(?i)(total|gst|tax|cgst|sgst|igst|inv|bill|date|upi|card|cash|₹|\brs\.?|\d+\.\d{2})', sec):
                    merged_lines.append(sec)
                    best_lower.add(low)

        result_data["status"] = "SUCCESS"
        result_data["extractedText"] = "\n".join(merged_lines)
        result_data["confidence"] = round(best_conf, 2)
        result_data["lines"] = merged_lines

    except Exception as e:
        result_data["status"] = "FALLBACK"
        result_data["error"] = str(e)
        result_data["traceback"] = traceback.format_exc()

    return result_data


def run_ocr(file_path):
    if not os.path.exists(file_path):
        print(json.dumps({"status": "ERROR", "error": f"File not found: {file_path}"}))
        return

    # 1. Digital PDF Direct Text Extraction (fast, near-100% accurate)
    if file_path.lower().endswith(".pdf"):
        pdf_res = extract_from_pdf_direct(file_path)
        if pdf_res:
            print(json.dumps(pdf_res, ensure_ascii=False))
            return

        # 2. Scanned PDF: Render up to 2 pages at high DPI and run image OCR
        temp_imgs = extract_pdf_page_images(file_path, max_pages=2)
        if temp_imgs:
            combined_lines = []
            confs = []
            last_res = None
            try:
                for img_path in temp_imgs:
                    res = run_image_ocr(img_path)
                    last_res = res
                    if res.get("status") == "SUCCESS":
                        combined_lines.extend(res.get("lines", []))
                        if res.get("confidence", 0) > 0:
                            confs.append(res["confidence"])
            finally:
                for img_path in temp_imgs:
                    if os.path.exists(img_path):
                        try:
                            os.remove(img_path)
                        except Exception:
                            pass

            if combined_lines:
                avg_conf = round(sum(confs) / len(confs), 2) if confs else 0.0
                print(json.dumps({
                    "status": "SUCCESS",
                    "ocrEngine": "Scanned PDF (pypdfium2 + OpenCV + EasyOCR)",
                    "extractedText": "\n".join(combined_lines),
                    "confidence": avg_conf,
                    "lines": combined_lines,
                }, ensure_ascii=False))
                return
            elif last_res:
                print(json.dumps(last_res, ensure_ascii=False))
                return

    # 3. Standard Image OCR (PNG, JPG, JPEG, BMP, etc.)
    res = run_image_ocr(file_path)
    print(json.dumps(res, ensure_ascii=False))


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print(json.dumps({"status": "ERROR", "error": "Missing image path argument"}))
    else:
        run_ocr(sys.argv[1])
