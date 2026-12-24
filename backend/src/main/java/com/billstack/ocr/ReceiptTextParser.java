package com.billstack.ocr;

import com.billstack.dto.OcrResultDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ReceiptTextParser {

    private static final Map<String, Integer> MONTH_MAP = new HashMap<>();
    static {
        MONTH_MAP.put("jan", 1); MONTH_MAP.put("january", 1);
        MONTH_MAP.put("feb", 2); MONTH_MAP.put("february", 2);
        MONTH_MAP.put("mar", 3); MONTH_MAP.put("march", 3);
        MONTH_MAP.put("apr", 4); MONTH_MAP.put("april", 4);
        MONTH_MAP.put("may", 5);
        MONTH_MAP.put("jun", 6); MONTH_MAP.put("june", 6);
        MONTH_MAP.put("jul", 7); MONTH_MAP.put("july", 7);
        MONTH_MAP.put("aug", 8); MONTH_MAP.put("august", 8);
        MONTH_MAP.put("sep", 9); MONTH_MAP.put("sept", 9); MONTH_MAP.put("september", 9);
        MONTH_MAP.put("oct", 10); MONTH_MAP.put("october", 10);
        MONTH_MAP.put("nov", 11); MONTH_MAP.put("november", 11);
        MONTH_MAP.put("dec", 12); MONTH_MAP.put("december", 12);
    }

    private static final List<String[]> KNOWN_VENDORS = List.of(
            new String[]{"amazon web services", "Amazon Web Services"},
            new String[]{"aws cloud", "Amazon Web Services"},
            new String[]{"amazon pay", "Amazon"},
            new String[]{"amazon.in", "Amazon"},
            new String[]{"amazon seller", "Amazon"},
            new String[]{"swiggy", "Swiggy"},
            new String[]{"zomato", "Zomato"},
            new String[]{"uber", "Uber"},
            new String[]{"ola cabs", "Ola"},
            new String[]{"ani technologies", "Ola"},
            new String[]{"rapido", "Rapido"},
            new String[]{"bharti airtel", "Airtel"},
            new String[]{"airtel", "Airtel"},
            new String[]{"reliance jio", "Reliance Jio"},
            new String[]{"reliance digital", "Reliance Digital"},
            new String[]{"jio", "Reliance Jio"},
            new String[]{"flipkart", "Flipkart"},
            new String[]{"bigbasket", "BigBasket"},
            new String[]{"blinkit", "Blinkit"},
            new String[]{"zepto", "Zepto"},
            new String[]{"dmart", "DMart"},
            new String[]{"avenue supermarts", "DMart"},
            new String[]{"starbucks", "Starbucks"},
            new String[]{"dominos", "Domino's Pizza"},
            new String[]{"domino's", "Domino's Pizza"},
            new String[]{"mcdonald", "McDonald's"},
            new String[]{"google cloud", "Google Cloud"},
            new String[]{"microsoft azure", "Microsoft Azure"},
            new String[]{"digitalocean", "DigitalOcean"},
            new String[]{"cloudflare", "Cloudflare"},
            new String[]{"openai", "OpenAI"},
            new String[]{"anthropic", "Anthropic"},
            new String[]{"adobe", "Adobe"},
            new String[]{"notion", "Notion"},
            new String[]{"figma", "Figma"},
            new String[]{"github", "GitHub"},
            new String[]{"razorpay", "Razorpay"},
            new String[]{"makemytrip", "MakeMyTrip"},
            new String[]{"indigo", "IndiGo"},
            new String[]{"air india", "Air India"}
    );

    private static final Set<String> INVOICE_STOP_WORDS = Set.of(
            "no", "num", "number", "date", "to", "from", "amount", "total",
            "details", "summary", "copy", "tax", "address", "for", "id",
            "bill", "invoice", "receipt", "gst", "gstin", "name", "phone", "page", "na", "n/a"
    );

    private static final Pattern DECIMAL_AMOUNT = Pattern.compile(
            "(?:₹|INR|RS\\.?|\\$|USD|€|EUR|£|GBP)?\\s*([0-9]{1,3}(?:,[0-9]{2,3})*\\.[0-9]{2})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern FLEX_AMOUNT = Pattern.compile(
            "(?:₹|INR|RS\\.?|\\$|USD|€|EUR|£|GBP)\\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\\.[0-9]{1,2})?)|\\b([0-9]{1,3}(?:,[0-9]{2,3})*\\.[0-9]{2})\\b|\\b([0-9]+(?:\\.[0-9]{1,2})?)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_LABELED_DMY = Pattern.compile(
            "(?:invoice\\s*date|bill\\s*date|receipt\\s*date|order\\s*date|txn\\s*date|dated|date|dt)\\s*[:=.#-]?\\s*(\\d{1,2})[-/.\\s](\\d{1,2}|[A-Za-z]{3,9})[-/.\\s](\\d{2,4})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_LABELED_YMD = Pattern.compile(
            "(?:invoice\\s*date|bill\\s*date|receipt\\s*date|order\\s*date|dated|date|dt)\\s*[:=.#-]?\\s*(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_ANY_DMY = Pattern.compile(
            "\\b(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2,4})\\b"
    );

    private static final Pattern DATE_ANY_DMONY = Pattern.compile(
            "\\b(\\d{1,2})[-/.,\\s]+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[-/.,\\s]+(\\d{2,4})\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_ANY_MONDY = Pattern.compile(
            "\\b(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\\s+(\\d{1,2}),?\\s+(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_ANY_YMD = Pattern.compile(
            "\\b(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b"
    );

    public OcrResultDto parseText(String rawText) {
        OcrResultDto result = new OcrResultDto();
        result.setRawText(rawText);
        Map<String, BigDecimal> confidences = new HashMap<>();

        if (rawText == null || rawText.trim().isEmpty()) {
            result.setOverallConfidence(BigDecimal.ZERO);
            return result;
        }

        String[] lines = Arrays.stream(rawText.split("\\r?\\n"))
                .map(String::trim)
                .filter(l -> !l.isEmpty())
                .toArray(String[]::new);

        // Currency detection
        String currency = extractCurrency(rawText);
        result.setCurrency(currency);

        // 1. Vendor
        String vendor = extractVendor(lines, rawText);
        result.setVendorName(vendor);
        boolean hasVendor = vendor != null && !"Unknown Vendor".equals(vendor);
        confidences.put("vendor", hasVendor ? new BigDecimal("92.00") : BigDecimal.ZERO);

        // 2. Date (prefer labeled invoice/bill date, never invent today silently at 95% confidence)
        LocalDate date = extractDate(rawText, lines);
        result.setReceiptDate(date);
        confidences.put("date", date != null ? new BigDecimal("94.00") : BigDecimal.ZERO);

        // 3. Tax & Subtotal (computed before total so we can cross-validate math!)
        BigDecimal subtotal = extractSubtotal(lines);
        BigDecimal tax = extractTax(lines);

        // 4. Total Amount (scored priority + math cross-validation!)
        BigDecimal total = extractTotal(lines, rawText, subtotal, tax);

        // Sanity check: tax cannot exceed total
        if (tax != null && total != null && tax.compareTo(total) >= 0) {
            tax = null;
        }

        result.setTotalAmount(total);
        result.setTaxAmount(tax);

        boolean mathMatches = false;
        if (subtotal != null && tax != null && total != null) {
            BigDecimal diff = subtotal.add(tax).subtract(total).abs();
            mathMatches = diff.compareTo(new BigDecimal("2.00")) <= 0;
        }

        if (total != null) {
            confidences.put("total", mathMatches ? new BigDecimal("99.00") : new BigDecimal("93.00"));
        } else {
            confidences.put("total", BigDecimal.ZERO);
        }
        confidences.put("tax", tax != null ? (mathMatches ? new BigDecimal("98.00") : new BigDecimal("88.00")) : BigDecimal.ZERO);

        // 5. Invoice Number
        String invNo = extractInvoiceNo(lines, rawText);
        result.setReceiptNumber(invNo);
        confidences.put("invoiceNo", invNo != null ? new BigDecimal("90.00") : BigDecimal.ZERO);

        // 6. Payment Mode (never fabricate CASH when absent)
        String payMode = extractPaymentMode(rawText);
        result.setPaymentMode(payMode);
        confidences.put("paymentMode", payMode != null ? new BigDecimal("88.00") : BigDecimal.ZERO);

        result.setFieldConfidences(confidences);

        // Weighted confidence: core financial fields carry highest weight
        double weighted =
                (confidences.get("vendor").doubleValue() * 0.25) +
                (confidences.get("total").doubleValue() * 0.35) +
                (confidences.get("date").doubleValue() * 0.20) +
                (confidences.get("tax").doubleValue() * 0.08) +
                (confidences.get("invoiceNo").doubleValue() * 0.07) +
                (confidences.get("paymentMode").doubleValue() * 0.05);

        if (mathMatches) {
            weighted = Math.min(99.5, weighted + 4.0);
        }

        result.setOverallConfidence(BigDecimal.valueOf(weighted).setScale(2, RoundingMode.HALF_UP));
        return result;
    }

    private String extractCurrency(String text) {
        String lower = text.toLowerCase();
        if (text.contains("₹") || lower.contains("inr") || lower.contains("cgst") || lower.contains("sgst")
                || lower.contains("igst") || lower.contains("gstin") || Pattern.compile("\\brs\\.?\\s*\\d").matcher(lower).find()) {
            return "INR";
        }
        if (text.contains("$") || lower.contains("usd")) return "USD";
        if (text.contains("€") || lower.contains("eur")) return "EUR";
        if (text.contains("£") || lower.contains("gbp")) return "GBP";
        return "INR";
    }

    private String extractVendor(String[] lines, String rawText) {
        String lowerFull = rawText.toLowerCase();
        // Check header lines first against known brands
        int headerLimit = Math.min(lines.length, 10);
        for (int i = 0; i < headerLimit; i++) {
            String low = lines[i].toLowerCase();
            for (String[] entry : KNOWN_VENDORS) {
                if (low.contains(entry[0])) {
                    return entry[1];
                }
            }
        }

        // Heuristic scoring across top lines
        String bestLine = null;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < Math.min(lines.length, 10); i++) {
            String line = lines[i].trim();
            if (line.length() < 3 || line.length() > 70) continue;

            String low = line.toLowerCase();
            if (low.matches(".*(tax invoice|cash memo|invoice|receipt|bill to|ship to|sold by|original for|duplicate for|gstin|pan no|cin no|phone|tel:|email|www\\.|http|@|pin code|pincode|subtotal|grand total|page \\d|thank you).*")) {
                continue;
            }
            if (low.matches(".*\\b(road|rd\\.?|street|st\\.?|avenue|sector|floor|plot|building|nagar|colony|delhi|mumbai|bangalore|bengaluru|hyderabad|chennai|pune|kolkata|noida|gurgaon|gurugram|indore|india\\s*-?\\s*\\d{6})\\b.*")) {
                continue;
            }
            // Reject mostly numeric / punctuation lines
            long letters = line.chars().filter(Character::isLetter).count();
            long digits = line.chars().filter(Character::isDigit).count();
            if (letters < 3 || digits > letters) continue;

            int score = 20 - (i * 2);
            if (low.matches(".*\\b(pvt|ltd|llp|inc|corp|technologies|solutions|services|enterprises|stores|mart|foods|cafe|restaurant)\\b.*")) {
                score += 12;
            }
            if (line.equals(line.toUpperCase()) && letters >= 4) {
                score += 4;
            }
            if (score > bestScore) {
                bestScore = score;
                bestLine = line;
            }
        }

        if (bestLine != null) {
            return bestLine.replaceAll("\\s+", " ").trim();
        }

        // Secondary fallback: known brand anywhere in text
        for (String[] entry : KNOWN_VENDORS) {
            if (lowerFull.contains(entry[0])) {
                return entry[1];
            }
        }
        return "Unknown Vendor";
    }

    private LocalDate extractDate(String rawText, String[] lines) {
        // Priority 1: Explicitly labeled invoice/bill date lines (skip "Due Date")
        for (String line : lines) {
            if (line.toLowerCase().contains("due date")) continue;
            Matcher mYmd = DATE_LABELED_YMD.matcher(line);
            if (mYmd.find()) {
                LocalDate parsed = buildSafeDate(parseInt(mYmd.group(1)), parseInt(mYmd.group(2)), parseInt(mYmd.group(3)));
                if (parsed != null) return parsed;
            }
            Matcher mDmy = DATE_LABELED_DMY.matcher(line);
            if (mDmy.find()) {
                int d = parseInt(mDmy.group(1));
                int m = parseMonth(mDmy.group(2));
                int y = normalizeYear(parseInt(mDmy.group(3)));
                LocalDate parsed = buildSafeDate(y, m, d);
                if (parsed != null) return parsed;
            }
        }

        // Priority 2: Any valid date pattern (skip due date lines)
        for (String line : lines) {
            if (line.toLowerCase().contains("due date")) continue;
            Matcher mYmd = DATE_ANY_YMD.matcher(line);
            if (mYmd.find()) {
                LocalDate parsed = buildSafeDate(parseInt(mYmd.group(1)), parseInt(mYmd.group(2)), parseInt(mYmd.group(3)));
                if (parsed != null) return parsed;
            }
            Matcher mDmony = DATE_ANY_DMONY.matcher(line);
            if (mDmony.find()) {
                LocalDate parsed = buildSafeDate(normalizeYear(parseInt(mDmony.group(3))), parseMonth(mDmony.group(2)), parseInt(mDmony.group(1)));
                if (parsed != null) return parsed;
            }
            Matcher mMondy = DATE_ANY_MONDY.matcher(line);
            if (mMondy.find()) {
                LocalDate parsed = buildSafeDate(parseInt(mMondy.group(3)), parseMonth(mMondy.group(1)), parseInt(mMondy.group(2)));
                if (parsed != null) return parsed;
            }
            Matcher mDmy = DATE_ANY_DMY.matcher(line);
            if (mDmy.find()) {
                LocalDate parsed = buildSafeDate(normalizeYear(parseInt(mDmy.group(3))), parseInt(mDmy.group(2)), parseInt(mDmy.group(1)));
                if (parsed != null) return parsed;
            }
        }

        return null;
    }

    private int normalizeYear(int year) {
        if (year >= 0 && year < 100) return 2000 + year;
        return year;
    }

    private LocalDate buildSafeDate(int year, int month, int day) {
        int maxYear = LocalDate.now().getYear() + 1;
        if (year < 2000 || year > maxYear || month < 1 || month > 12 || day < 1 || day > 31) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (Exception e) {
            return null;
        }
    }

    private int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return -1;
        }
    }

    private int parseMonth(String monthStr) {
        if (monthStr == null) return -1;
        String clean = monthStr.toLowerCase().trim();
        if (MONTH_MAP.containsKey(clean)) {
            return MONTH_MAP.get(clean);
        }
        return parseInt(clean);
    }

    private BigDecimal extractSubtotal(String[] lines) {
        for (String line : lines) {
            String low = line.toLowerCase();
            if (low.matches(".*\\b(sub\\s*-?\\s*total|taxable\\s*(amount|value)|net\\s*before\\s*tax)\\b.*")) {
                BigDecimal val = extractLastAmountFromLine(line, true);
                if (val != null && val.compareTo(BigDecimal.ZERO) > 0) {
                    return val;
                }
            }
        }
        return null;
    }

    private BigDecimal extractTax(String[] lines) {
        BigDecimal cgst = null;
        BigDecimal sgst = null;
        BigDecimal utgst = null;
        BigDecimal igst = null;
        BigDecimal genericTax = null;

        for (String line : lines) {
            String low = line.toLowerCase();
            // Skip GSTIN / Tax ID / HSN / SAC lines
            if (low.matches(".*\\b(gstin|gst\\s*no|gst\\s*number|tax\\s*id|vat\\s*no|hsn|sac|pan|cin)\\b.*")) {
                continue;
            }
            // Strip percentage tokens like "@ 9%", "(18%)", "9.0%" so we never extract the rate as the tax amount!
            String stripped = line.replaceAll("@?\\s*\\(?\\d+(?:\\.\\d+)?\\s*%\\)?", " ");

            if (low.contains("cgst")) {
                BigDecimal val = extractLastAmountFromLine(stripped, false);
                if (isReasonableAmount(val)) cgst = (cgst == null) ? val : cgst.add(val);
            } else if (low.contains("sgst")) {
                BigDecimal val = extractLastAmountFromLine(stripped, false);
                if (isReasonableAmount(val)) sgst = (sgst == null) ? val : sgst.add(val);
            } else if (low.contains("utgst")) {
                BigDecimal val = extractLastAmountFromLine(stripped, false);
                if (isReasonableAmount(val)) utgst = (utgst == null) ? val : utgst.add(val);
            } else if (low.contains("igst")) {
                BigDecimal val = extractLastAmountFromLine(stripped, false);
                if (isReasonableAmount(val)) igst = (igst == null) ? val : igst.add(val);
            } else if (low.matches(".*\\b(total\\s*gst|total\\s*tax|tax\\s*amount|gst\\s*amount|sales\\s*tax|vat|service\\s*tax|gst|tax)\\b.*")) {
                if (low.contains("taxable") || low.contains("tax invoice") || low.contains("inclusive")) {
                    continue;
                }
                BigDecimal val = extractLastAmountFromLine(stripped, false);
                if (isReasonableAmount(val)) {
                    genericTax = val;
                }
            }
        }

        BigDecimal summedGst = BigDecimal.ZERO;
        boolean hasComponent = false;
        if (cgst != null) { summedGst = summedGst.add(cgst); hasComponent = true; }
        if (sgst != null) { summedGst = summedGst.add(sgst); hasComponent = true; }
        if (utgst != null) { summedGst = summedGst.add(utgst); hasComponent = true; }
        if (igst != null) { summedGst = summedGst.add(igst); hasComponent = true; }

        if (hasComponent && summedGst.compareTo(BigDecimal.ZERO) > 0) {
            return summedGst.setScale(2, RoundingMode.HALF_UP);
        }
        return genericTax != null ? genericTax.setScale(2, RoundingMode.HALF_UP) : null;
    }

    private BigDecimal extractTotal(String[] lines, String rawText, BigDecimal subtotal, BigDecimal tax) {
        record Candidate(BigDecimal amount, int score, int lineIdx) {}
        List<Candidate> candidates = new ArrayList<>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String low = line.toLowerCase();

            // Strictly ignore non-total lines
            if (low.matches(".*\\b(sub\\s*-?\\s*total|total\\s*qty|total\\s*quantity|total\\s*items?|total\\s*units?|total\\s*weight|total\\s*tax|total\\s*gst|total\\s*discount|total\\s*savings|savings|round\\s*off|gstin|phone|mobile|tel|pincode|zip|hsn|sac)\\b.*")) {
                continue;
            }

            int baseScore = 0;
            if (low.matches(".*\\b(grand\\s*total|net\\s*payable|total\\s*payable|amount\\s*payable|net\\s*amount|amount\\s*due|balance\\s*due|final\\s*total|bill\\s*amount|total\\s*due|invoice\\s*total)\\b.*")) {
                baseScore = 100;
            } else if (low.matches(".*\\b(total\\s*amount|amount\\s*paid|net\\s*total|gross\\s*total|total\\s*inr|total\\s*usd|paid\\s*amount|payable)\\b.*")) {
                baseScore = 85;
            } else if (low.matches(".*\\btotal\\b.*")) {
                baseScore = 60;
            }

            if (baseScore > 0) {
                BigDecimal val = extractLastAmountFromLine(line, true);
                if (isReasonableAmount(val)) {
                    int score = baseScore;
                    // Favor lines closer to the bottom of the receipt
                    if (i >= lines.length / 2) score += 8;
                    // Strong bonus when math checks out: subtotal + tax ≈ total
                    if (subtotal != null && tax != null) {
                        BigDecimal diff = subtotal.add(tax).subtract(val).abs();
                        if (diff.compareTo(new BigDecimal("2.00")) <= 0) {
                            score += 50;
                        }
                    } else if (subtotal != null && val.compareTo(subtotal) >= 0) {
                        score += 10;
                    }
                    candidates.add(new Candidate(val.setScale(2, RoundingMode.HALF_UP), score, i));
                }
            }
        }

        if (!candidates.isEmpty()) {
            candidates.sort((a, b) -> {
                int cmp = Integer.compare(b.score, a.score);
                if (cmp != 0) return cmp;
                cmp = Integer.compare(b.lineIdx, a.lineIdx);
                if (cmp != 0) return cmp;
                return b.amount.compareTo(a.amount);
            });
            return candidates.get(0).amount;
        }

        // Fallback: if we extracted both subtotal & tax, compute sum
        if (subtotal != null && tax != null) {
            return subtotal.add(tax).setScale(2, RoundingMode.HALF_UP);
        }

        // Last resort: largest currency decimal amount in the bottom 60% of the document
        BigDecimal maxVal = null;
        int startIdx = (int) (lines.length * 0.4);
        for (int i = startIdx; i < lines.length; i++) {
            Matcher m = DECIMAL_AMOUNT.matcher(lines[i]);
            while (m.find()) {
                BigDecimal val = parseAmount(m.group(1));
                if (isReasonableAmount(val) && (maxVal == null || val.compareTo(maxVal) > 0)) {
                    maxVal = val;
                }
            }
        }
        return maxVal != null ? maxVal.setScale(2, RoundingMode.HALF_UP) : null;
    }

    private BigDecimal extractLastAmountFromLine(String line, boolean preferDecimal) {
        // Strip leading dates so "Date 24/12/2026 Total 590.00" doesn't capture date digits
        String clean = line.replaceAll("\\b\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b", " ")
                .replaceAll("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b", " ");

        Matcher decMatcher = DECIMAL_AMOUNT.matcher(clean);
        BigDecimal lastDec = null;
        while (decMatcher.find()) {
            BigDecimal v = parseAmount(decMatcher.group(1));
            if (v != null && v.compareTo(BigDecimal.ZERO) > 0) {
                lastDec = v;
            }
        }
        if (lastDec != null) return lastDec;

        if (!preferDecimal) {
            // Try integer only after colon/currency/equals
            Matcher cur = Pattern.compile("(?:[:=]|₹|INR|RS\\.?|\\$|USD|€|EUR|£|GBP)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)", Pattern.CASE_INSENSITIVE).matcher(clean);
            BigDecimal last = null;
            while (cur.find()) {
                BigDecimal v = parseAmount(cur.group(1));
                if (v != null && v.compareTo(BigDecimal.ZERO) > 0 && v.compareTo(new BigDecimal("10000000")) < 0) {
                    last = v;
                }
            }
            return last;
        }

        Matcher flex = FLEX_AMOUNT.matcher(clean);
        BigDecimal lastFlex = null;
        while (flex.find()) {
            String raw = flex.group(1) != null ? flex.group(1) : (flex.group(2) != null ? flex.group(2) : flex.group(3));
            BigDecimal v = parseAmount(raw);
            if (v != null && v.compareTo(BigDecimal.ZERO) > 0 && v.compareTo(new BigDecimal("10000000")) < 0) {
                lastFlex = v;
            }
        }
        return lastFlex;
    }

    private BigDecimal parseAmount(String raw) {
        if (raw == null) return null;
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isReasonableAmount(BigDecimal val) {
        return val != null
                && val.compareTo(BigDecimal.ZERO) > 0
                && val.compareTo(new BigDecimal("100000000")) < 0;
    }

    private String extractInvoiceNo(String[] lines, String rawText) {
        Pattern invPattern = Pattern.compile(
                "(?:tax\\s*invoice\\s*(?:no|num|number|#)|invoice\\s*(?:no|num|number|#)|receipt\\s*(?:no|num|number|#)|bill\\s*(?:no|num|number|#)|order\\s*(?:id|no|number|#)|inv\\s*(?:no|#)|txn\\s*(?:id|no)|ref\\s*(?:no|#)|token\\s*(?:no|#))\\s*[:=.#-]?\\s*([A-Za-z0-9][A-Za-z0-9/_-]{1,40})",
                Pattern.CASE_INSENSITIVE
        );
        for (String line : lines) {
            Matcher m = invPattern.matcher(line);
            while (m.find()) {
                String candidate = m.group(1).trim().replaceAll("[,;:.]+$", "");
                String low = candidate.toLowerCase();
                if (!INVOICE_STOP_WORDS.contains(low)
                        && candidate.length() >= 3
                        && candidate.chars().anyMatch(Character::isDigit)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private String extractPaymentMode(String text) {
        if (text == null) return null;
        String lower = text.toLowerCase();
        if (lower.matches("(?s).*\\b(upi|gpay|google\\s*pay|phonepe|paytm|bhim)\\b.*")
                || lower.matches("(?s).*@[a-z]{2,}(okaxis|okhdfcbank|okicici|oksbi|ybl|ibl|axl|paytm).*")) {
            return "UPI";
        }
        if (lower.matches("(?s).*\\b(neft|rtgs|imps|net\\s*banking|netbanking|bank\\s*transfer|wire\\s*transfer)\\b.*")) {
            return "NET_BANKING";
        }
        if (lower.matches("(?s).*\\b(credit\\s*card|debit\\s*card|visa|mastercard|rupay|amex|card\\s*ending|card\\s*no|pos\\s*sale)\\b.*")) {
            return "CARD";
        }
        if (lower.matches("(?s).*\\b(wallet|amazon\\s*pay)\\b.*")) {
            return "WALLET";
        }
        if (lower.matches("(?s).*\\b(cash\\s*memo|paid\\s*by\\s*cash|cash\\s*tendered|payment\\s*mode\\s*[:=]?\\s*cash|\\bcash\\b)\\b.*")) {
            return "CASH";
        }
        return null;
    }
}
