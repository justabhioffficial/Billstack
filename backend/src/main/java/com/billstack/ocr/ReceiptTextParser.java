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
            new String[]{"amazon.in", "Amazon"},
            new String[]{"amazon seller services", "Amazon"},
            new String[]{"amazon retail india", "Amazon"},
            new String[]{"amazon pay", "Amazon"},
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

    // FIXED: Negative lookbehind prevents slicing leading digits from unformatted 4+ digit numbers (e.g. 1758.20)!
    private static final Pattern DECIMAL_AMOUNT = Pattern.compile(
            "(?<![0-9,])([0-9]{1,3}(?:,[0-9]{2,3})+\\.[0-9]{2}|[0-9]+\\.[0-9]{2})(?![0-9])"
    );

    private static final Pattern FLEX_AMOUNT = Pattern.compile(
            "(?:₹|INR|RS\\.?|\\$|USD|€|EUR|£|GBP)\\s*([0-9]{1,3}(?:,[0-9]{2,3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)|(?<![0-9,])([0-9]{1,3}(?:,[0-9]{2,3})+\\.[0-9]{2}|[0-9]+\\.[0-9]{2})(?![0-9])|(?<![0-9,])([0-9]+(?:\\.[0-9]{1,2})?)(?![0-9])",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_INVOICE_ONLY_DMY = Pattern.compile(
            "(?:invoice\\s*date|bill\\s*date|receipt\\s*date)\\s*[:=.#-]?\\s*(\\d{1,2})[-/.\\s](\\d{1,2}|[A-Za-z]{3,9})[-/.\\s](\\d{2,4})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DATE_INVOICE_ONLY_YMD = Pattern.compile(
            "(?:invoice\\s*date|bill\\s*date|receipt\\s*date)\\s*[:=.#-]?\\s*(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})",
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

    private static final Pattern DATE_ANY_DMY = Pattern.compile("\\b(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2,4})\\b");
    private static final Pattern DATE_ANY_DMONY = Pattern.compile(
            "\\b(\\d{1,2})[-/.,\\s]+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[-/.,\\s]+(\\d{2,4})\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DATE_ANY_MONDY = Pattern.compile(
            "\\b(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\\s+(\\d{1,2}),?\\s+(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DATE_ANY_YMD = Pattern.compile("\\b(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b");

    // Invoice-specific patterns (strictly prioritized over Order ID / Ref No!)
    // Longest alternatives ("number" before "num" before "no") + allows "No. : INV-2026-0491"
    private static final Pattern PRIMARY_INVOICE_NO = Pattern.compile(
            "(?:tax\\s*invoice\\s*(?:number\\b|num\\b|no\\b|#)|invoice\\s*(?:number\\b|num\\b|no\\b|#)|bill\\s*(?:number\\b|num\\b|no\\b|#)|receipt\\s*(?:number\\b|num\\b|no\\b|#)|inv\\s*(?:number\\b|num\\b|no\\b|#))(?:\\s*[:=.#-]){0,3}\\s*([A-Za-z0-9][A-Za-z0-9/_-]{1,40})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SECONDARY_ORDER_NO = Pattern.compile(
            "(?:order\\s*(?:number\\b|num\\b|no\\b|id\\b|#)|txn\\s*(?:id\\b|no\\b)|transaction\\s*(?:id\\b|number\\b|no\\b)|ref\\s*(?:number\\b|no\\b|#)|token\\s*(?:number\\b|no\\b|#))(?:\\s*[:=.#-]){0,3}\\s*([A-Za-z0-9][A-Za-z0-9/_-]{1,40})",
            Pattern.CASE_INSENSITIVE
    );

    public OcrResultDto parseText(String rawText) {
        OcrResultDto result = new OcrResultDto();
        result.setRawText(rawText);
        Map<String, BigDecimal> confidences = new HashMap<>();
        Map<String, String> evidence = new HashMap<>();
        Map<String, String> parsingStatus = new HashMap<>();

        if (rawText == null || rawText.trim().isEmpty()) {
            result.setOverallConfidence(BigDecimal.ZERO);
            result.setFieldConfidences(confidences);
            result.setFieldEvidence(evidence);
            result.setFieldParsingStatus(parsingStatus);
            return result;
        }

        // Normalize non-breaking spaces, smart dashes, zero-width chars, and Tesseract ₹ misreads on Indian GST receipts
        String normalizedText = rawText
                .replace('\u00A0', ' ')
                .replace('\u20B9', '₹')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replaceAll("[\\u200B-\\u200D\\uFEFF]", "");

        String lowerCheck = normalizedText.toLowerCase();
        boolean likelyIndian = normalizedText.contains("₹") || lowerCheck.contains("gstin")
                || lowerCheck.contains("cgst") || lowerCheck.contains("sgst")
                || lowerCheck.contains("igst") || lowerCheck.contains("rupees")
                || lowerCheck.contains("inr");
        if (likelyIndian) {
            // Tesseract often reads the Rupee symbol ₹ as €, £, ¥, or stray 'R' before a formatted decimal amount
            normalizedText = normalizedText
                    .replaceAll("(?<![A-Za-z0-9])[€£¥]\\s*(?=\\d)", "₹")
                    .replaceAll("(?<=[:=\\s])R\\s*(?=\\d[\\d,]*\\.\\d{2})", "₹");
        }

        String[] lines = Arrays.stream(normalizedText.split("\\r?\\n"))
                .map(l -> l.replaceAll("[ \\t]+", " ").trim())
                .filter(l -> !l.isEmpty())
                .toArray(String[]::new);

        // Currency detection
        String currency = extractCurrency(normalizedText);
        result.setCurrency(currency);

        // 1. Vendor
        String vendor = extractVendor(lines, normalizedText);
        result.setVendorName(vendor);
        boolean hasVendor = vendor != null && !"Unknown Vendor".equals(vendor);
        confidences.put("vendor", hasVendor ? new BigDecimal("95.00") : BigDecimal.ZERO);
        parsingStatus.put("vendor", hasVendor ? "EXTRACTED" : "MISSING");
        if (hasVendor) {
            String ev = findEvidenceLine(lines, vendor);
            if (ev != null) evidence.put("vendor", ev);
        }

        // 2. Date (prefer Invoice Date / Bill Date over Order Date / Due Date)
        LocalDate date = extractDate(lines);
        result.setReceiptDate(date);
        confidences.put("date", date != null ? new BigDecimal("96.00") : BigDecimal.ZERO);
        parsingStatus.put("date", date != null ? "EXTRACTED" : "MISSING");
        if (date != null) {
            String ev = findFirstMatchingLine(lines, "(?i)(invoice\\s*date|bill\\s*date|receipt\\s*date|order\\s*date|dated|date)");
            if (ev != null) evidence.put("date", ev);
        }

        // 3. Extract structured tax breakdown, subtotal, discount, additional charges & tax-inclusive flag
        BigDecimal subtotal = extractSubtotal(lines);
        BigDecimal discount = extractDiscount(lines);
        BigDecimal additionalCharges = extractAdditionalCharges(lines);
        Boolean taxInclusive = detectTaxInclusive(normalizedText);

        TaxBreakdown taxBreakdown = extractTaxBreakdown(lines);
        BigDecimal tax = taxBreakdown.totalTax();

        BigDecimal[] totalRowPair = extractTotalRowTaxAndTotal(lines);
        if (totalRowPair != null && totalRowPair[0] != null) {
            if (tax == null) {
                tax = totalRowPair[0];
            } else if (totalRowPair[1] != null && tax.compareTo(totalRowPair[0]) != 0) {
                BigDecimal taxDiff = tax.subtract(totalRowPair[0]).abs();
                if (taxDiff.compareTo(new BigDecimal("0.05")) > 0) {
                    tax = totalRowPair[0];
                }
            }
        }

        BigDecimal total = extractTotal(lines, subtotal, tax);
        if (total == null && totalRowPair != null && totalRowPair[1] != null) {
            total = totalRowPair[1];
        }
        if (totalRowPair != null && totalRowPair[0] != null && totalRowPair[1] != null) {
            if (total == null || total.compareTo(totalRowPair[1]) < 0) {
                total = totalRowPair[1];
                tax = totalRowPair[0];
            }
        }

        // Cross-check with "Amount in Words" if present!
        BigDecimal wordsAmount = extractAmountFromWords(lines);
        if (wordsAmount != null && wordsAmount.compareTo(BigDecimal.ZERO) > 0) {
            if (total == null) {
                total = wordsAmount.setScale(2, RoundingMode.HALF_UP);
            } else if (totalRowPair != null && totalRowPair[1] != null
                    && wordsAmount.subtract(totalRowPair[1]).abs().compareTo(new BigDecimal("1.00")) <= 0) {
                total = totalRowPair[1];
            } else if (wordsAmount.subtract(total).abs().compareTo(new BigDecimal("2.00")) > 0) {
                String totalStr = total.stripTrailingZeros().toPlainString();
                String wordsStr = wordsAmount.stripTrailingZeros().toPlainString();
                if (totalStr.endsWith(wordsStr)) {
                    total = wordsAmount.setScale(2, RoundingMode.HALF_UP);
                } else {
                    // Never trust a stray non-decimal digit (like '5' from '5%' or 'DEL5') over exact Amount in Words!
                    boolean totalLooksStray = total.scale() == 0
                            || (total.stripTrailingZeros().scale() <= 0 && total.compareTo(new BigDecimal("20")) < 0);
                    if (totalLooksStray && wordsAmount.compareTo(total) > 0) {
                        total = wordsAmount.setScale(2, RoundingMode.HALF_UP);
                    }
                }
            }
        }

        // NEVER silently fabricate tax = total - subtotal or drop suspicious tax!
        // Preserve extracted tax values as-is so FinancialValidationService catches real errors.
        result.setSubtotalAmount(subtotal);
        result.setTaxableAmount(subtotal);
        result.setCgstAmount(taxBreakdown.cgst());
        result.setSgstAmount(taxBreakdown.sgst());
        result.setIgstAmount(taxBreakdown.igst());
        result.setDiscountAmount(discount);
        result.setAdditionalCharges(additionalCharges);
        result.setTaxInclusive(taxInclusive);
        result.setTotalAmount(total);
        result.setTaxAmount(tax);

        boolean mathMatches = false;
        if (subtotal != null && tax != null && total != null) {
            BigDecimal disc = discount != null ? discount : BigDecimal.ZERO;
            BigDecimal chg = additionalCharges != null ? additionalCharges : BigDecimal.ZERO;
            BigDecimal exclDiff = subtotal.add(tax).subtract(disc).add(chg).subtract(total).abs();
            BigDecimal inclDiff = subtotal.subtract(disc).add(chg).subtract(total).abs();
            mathMatches = exclDiff.compareTo(new BigDecimal("1.00")) <= 0
                    || inclDiff.compareTo(new BigDecimal("1.00")) <= 0;
        }
        boolean wordsMatches = wordsAmount != null && total != null
                && wordsAmount.subtract(total).abs().compareTo(new BigDecimal("1.00")) <= 0;

        if (total != null) {
            confidences.put("total", (mathMatches || wordsMatches) ? new BigDecimal("99.50") : new BigDecimal("94.00"));
            parsingStatus.put("total", (mathMatches || wordsMatches) ? "VERIFIED_BY_MATH" : "EXTRACTED");
            String ev = findFirstMatchingLine(lines, "(?i)(grand\\s*total|net\\s*payable|total\\s*payable|amount\\s*payable|total\\s*amount|\\btotal\\b)");
            if (ev != null) evidence.put("total", ev);
        } else {
            confidences.put("total", BigDecimal.ZERO);
            parsingStatus.put("total", "MISSING");
        }
        confidences.put("tax", tax != null ? (mathMatches ? new BigDecimal("99.00") : new BigDecimal("90.00")) : BigDecimal.ZERO);
        parsingStatus.put("tax", tax != null ? "EXTRACTED" : "NOT_PRESENT");
        if (tax != null) {
            String ev = findFirstMatchingLine(lines, "(?i)(cgst|sgst|igst|total\\s*gst|total\\s*tax|tax\\s*amount|\\bgst\\b)");
            if (ev != null) evidence.put("tax", ev);
        }

        // 5. Invoice Number (Invoice No strictly beats Order ID!)
        String invNo = extractInvoiceNo(lines);
        result.setReceiptNumber(invNo);
        confidences.put("invoiceNo", invNo != null ? new BigDecimal("95.00") : BigDecimal.ZERO);
        parsingStatus.put("invoiceNo", invNo != null ? "EXTRACTED" : "NOT_PRESENT");
        if (invNo != null) {
            String ev = findEvidenceLine(lines, invNo);
            if (ev != null) evidence.put("invoiceNo", ev);
        }

        // 6. Payment Mode (never fabricate CASH when absent)
        String payMode = extractPaymentMode(normalizedText, lines);
        result.setPaymentMode(payMode);
        confidences.put("paymentMode", payMode != null ? new BigDecimal("92.00") : BigDecimal.ZERO);
        parsingStatus.put("paymentMode", payMode != null ? "EXTRACTED" : "NOT_PRESENT");
        if (payMode != null) {
            String ev = findFirstMatchingLine(lines, "(?i)(mode\\s*of\\s*payment|payment\\s*mode|^mode\\s*:|upi|gpay|phonepe|paytm|card|neft|rtgs|imps|cash\\s*paid|paid\\s*by\\s*cash)");
            if (ev != null) evidence.put("paymentMode", ev);
        }

        result.setFieldConfidences(confidences);
        result.setFieldEvidence(evidence);
        result.setFieldParsingStatus(parsingStatus);

        // Compute required-field score WITHOUT penalizing legitimately absent optional fields (non-GST, no invoice #)!
        double requiredScore =
                (confidences.get("vendor").doubleValue() * 0.30) +
                (confidences.get("total").doubleValue() * 0.45) +
                (confidences.get("date").doubleValue() * 0.25);

        if (mathMatches || wordsMatches) {
            requiredScore = Math.min(99.5, requiredScore + 2.5);
        }

        result.setOverallConfidence(BigDecimal.valueOf(requiredScore).setScale(2, RoundingMode.HALF_UP));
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
        // Priority 1: Check header lines against well-known brands (handles amazon.in, AWS, Swiggy, Flipkart, etc.)
        int headerLimit = Math.min(lines.length, 15);
        for (int i = 0; i < headerLimit; i++) {
            String low = lines[i].toLowerCase();
            for (String[] entry : KNOWN_VENDORS) {
                if (low.contains(entry[0])) {
                    return entry[1];
                }
            }
        }

        // Priority 2: "Sold By :" line (for marketplaces without brand logo text)
        for (int i = 0; i < lines.length - 1; i++) {
            if (lines[i].toLowerCase().matches("^sold\\s*by\\s*:?.*")) {
                String inline = lines[i].replaceFirst("(?i)^sold\\s*by\\s*:?", "").trim();
                String candidate = !inline.isEmpty() && inline.length() >= 3 ? inline : lines[i + 1].trim();
                candidate = candidate.replaceAll("(?i)\\s*billing\\s*address.*", "").trim();
                if (candidate.length() >= 3 && candidate.length() <= 80) {
                    return candidate;
                }
            }
        }

        // Priority 2.5: Indian invoice footer "For <Vendor Name>" (clean of header logo icon artifacts like "N NextGen Digital")
        for (int i = lines.length - 1; i >= Math.max(0, lines.length - 10); i--) {
            String l = lines[i].trim();
            if (l.matches("(?i)^for\\s+[A-Za-z][A-Za-z0-9 &.,'-]{2,60}$")) {
                String candidate = l.replaceFirst("(?i)^for\\s+", "").replaceAll("[:.,]+$", "").trim();
                String lowCand = candidate.toLowerCase();
                if (!lowCand.matches(".*\\b(recipient|office|customer|original|duplicate|more|any|queries|assistance|support|help|billing|shipping|details|information|tax|payment|invoice|order|return)\\b.*")
                        && candidate.length() >= 3) {
                    return candidate;
                }
            }
        }

        // Priority 3: Heuristic scoring across top lines
        String bestLine = null;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < Math.min(lines.length, 10); i++) {
            String line = lines[i].trim();
            if (line.length() < 3 || line.length() > 70) continue;

            String low = line.toLowerCase();
            if (low.matches(".*(tax invoice|cash memo|bill of supply|invoice|receipt|bill to|ship to|sold by|original for|duplicate for|gstin|pan no|cin no|phone|tel:|email|www\\.|http|@|pin code|pincode|subtotal|grand total|page \\d|thank you|please note).*")) {
                continue;
            }
            if (low.matches(".*\\b(road|rd\\.?|street|st\\.?|avenue|sector|floor|plot|building|nagar|colony|delhi|mumbai|bangalore|bengaluru|hyderabad|chennai|pune|kolkata|noida|gurgaon|gurugram|indore|india\\s*-?\\s*\\d{6})\\b.*")) {
                continue;
            }
            long letters = line.chars().filter(Character::isLetter).count();
            long digits = line.chars().filter(Character::isDigit).count();
            if (letters < 3 || digits > letters) continue;

            int score = 20 - (i * 2);
            if (low.matches(".*\\b(pvt|ltd|llp|inc|corp|private|limited|technologies|solutions|services|enterprises|stores|mart|foods|cafe|restaurant)\\b.*")) {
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
            return bestLine.replaceAll("^[^A-Za-z0-9]+", "").replaceAll("\\s+", " ").trim();
        }

        // Fallback: known brand anywhere in document
        String lowerFull = rawText.toLowerCase();
        for (String[] entry : KNOWN_VENDORS) {
            if (lowerFull.contains(entry[0])) {
                return entry[1];
            }
        }
        return "Unknown Vendor";
    }

    private LocalDate extractDate(String[] lines) {
        // Priority 1: Specifically "Invoice Date" / "Bill Date" / "Receipt Date" (even when on the same line as Order Date!)
        for (String line : lines) {
            String low = line.toLowerCase();
            if (low.contains("due date") || low.contains("print date")) continue;
            if (low.matches(".*\\b(invoice\\s*date|bill\\s*date|receipt\\s*date)\\b.*")) {
                LocalDate d = matchInvoiceDateOnly(line);
                if (d != null) return d;
            }
        }
        // Priority 2: Other labeled dates ("Order Date", "Date:", "Dated:")
        for (String line : lines) {
            String low = line.toLowerCase();
            if (low.contains("due date") || low.contains("print date")) continue;
            LocalDate d = matchLabeledDate(line);
            if (d != null) return d;
        }
        // Priority 3: Any valid date pattern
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

    private LocalDate matchInvoiceDateOnly(String line) {
        Matcher mYmd = DATE_INVOICE_ONLY_YMD.matcher(line);
        if (mYmd.find()) {
            LocalDate parsed = buildSafeDate(parseInt(mYmd.group(1)), parseInt(mYmd.group(2)), parseInt(mYmd.group(3)));
            if (parsed != null) return parsed;
        }
        Matcher mDmy = DATE_INVOICE_ONLY_DMY.matcher(line);
        if (mDmy.find()) {
            int d = parseInt(mDmy.group(1));
            int m = parseMonth(mDmy.group(2));
            int y = normalizeYear(parseInt(mDmy.group(3)));
            LocalDate parsed = buildSafeDate(y, m, d);
            if (parsed != null) return parsed;
        }
        return null;
    }

    private LocalDate matchLabeledDate(String line) {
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
            if (low.matches(".*\\b(sub\\s*-?\\s*total|taxable\\s*(amount|value)|net\\s*before\\s*tax|net\\s*amount)\\b.*")) {
                // Skip pure header lines like "Net Amount Tax Rate Tax Type"
                if (low.contains("tax rate") || low.contains("tax type")) continue;
                BigDecimal val = extractLastAmountFromLine(line, true);
                if (isReasonableAmount(val)) {
                    return val;
                }
            }
        }
        return null;
    }

    /**
     * Handles Amazon.in / Flipkart / GST invoice summary rows like:
     * "TOTAL: ₹6.81 ₹143.00" (first decimal = tax, last decimal = grand total!)
     */
    private BigDecimal[] extractTotalRowTaxAndTotal(String[] lines) {
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String low = line.toLowerCase().trim();
            if (low.matches("^total\\s*:?(\\s+.*)?$") && !low.contains("qty") && !low.contains("items") && !low.contains("discount")) {
                String targetLine = line;
                List<BigDecimal> decimals = extractAllDecimalAmounts(targetLine);
                if (decimals.isEmpty() && i + 1 < lines.length) {
                    decimals = extractAllDecimalAmounts(lines[i + 1]);
                }
                if (decimals.size() >= 2) {
                    BigDecimal first = decimals.get(decimals.size() - 2);
                    BigDecimal last = decimals.get(decimals.size() - 1);
                    if (isReasonableAmount(first) && isReasonableAmount(last) && first.compareTo(last) < 0) {
                        // Sanity: tax should be <= 40% of grand total on a standard GST invoice
                        BigDecimal ratio = first.divide(last, 4, RoundingMode.HALF_UP);
                        if (ratio.compareTo(new BigDecimal("0.40")) <= 0) {
                            return new BigDecimal[]{first.setScale(2, RoundingMode.HALF_UP), last.setScale(2, RoundingMode.HALF_UP)};
                        }
                    }
                }
            }
        }
        return null;
    }

    private record TaxBreakdown(BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal totalTax) {}

    private BigDecimal extractDiscount(String[] lines) {
        for (String line : lines) {
            String low = line.toLowerCase();
            if (low.matches(".*\\b(total\\s*discount|discount|promo\\s*code|coupon\\s*discount|less\\s*:?\\s*discount)\\b.*")) {
                BigDecimal val = extractLastAmountFromLine(line, true);
                if (isReasonableAmount(val)) {
                    return val.setScale(2, RoundingMode.HALF_UP);
                }
            }
        }
        return null;
    }

    private BigDecimal extractAdditionalCharges(String[] lines) {
        BigDecimal totalCharges = null;
        for (String line : lines) {
            String low = line.toLowerCase();
            if (low.matches(".*\\b(delivery\\s*fee|delivery\\s*charge|shipping\\s*charge|shipping\\s*fee|packaging\\s*charge|handling\\s*charge|service\\s*charge|platform\\s*fee|convenience\\s*fee)\\b.*")) {
                BigDecimal val = extractLastAmountFromLine(line, true);
                if (isReasonableAmount(val)) {
                    totalCharges = totalCharges == null ? val : totalCharges.add(val);
                }
            }
        }
        return totalCharges != null ? totalCharges.setScale(2, RoundingMode.HALF_UP) : null;
    }

    private Boolean detectTaxInclusive(String text) {
        String low = text.toLowerCase();
        if (low.contains("inclusive of all taxes") || low.contains("incl. of all taxes")
                || low.contains("gst included") || low.contains("tax included")
                || low.contains("incl. gst") || low.contains("inclusive of gst")) {
            return Boolean.TRUE;
        }
        if (low.contains("exclusive of gst") || low.contains("excl. gst")
                || low.contains("plus gst") || low.contains("+ gst")) {
            return Boolean.FALSE;
        }
        return null;
    }

    private String findEvidenceLine(String[] lines, String needle) {
        if (needle == null || needle.isBlank()) return null;
        String lowNeedle = needle.toLowerCase();
        for (String l : lines) {
            if (l.toLowerCase().contains(lowNeedle)) {
                return l.length() > 500 ? l.substring(0, 500) : l;
            }
        }
        return null;
    }

    private String findFirstMatchingLine(String[] lines, String regex) {
        Pattern p = Pattern.compile(regex);
        for (String l : lines) {
            if (p.matcher(l).find()) {
                return l.length() > 500 ? l.substring(0, 500) : l;
            }
        }
        return null;
    }

    private TaxBreakdown extractTaxBreakdown(String[] lines) {
        BigDecimal cgst = null;
        BigDecimal sgst = null;
        BigDecimal utgst = null;
        BigDecimal igst = null;
        BigDecimal genericTax = null;

        for (String line : lines) {
            String low = line.toLowerCase();
            if (low.matches(".*\\b(gstin|gst\\s*no|gst\\s*number|tax\\s*id|vat\\s*no|hsn|sac|pan|cin|tax\\s*rate|tax\\s*type|tax\\s*invoice|reverse\\s*charge)\\b.*")) {
                continue;
            }
            String stripped = line.replaceAll("@?\\s*\\(?\\d+(?:\\.\\d+)?\\s*%\\)?", " ");

            // Handle multiple GST components on the SAME line (e.g. "CGST 9% 180.00 SGST 9% 180.00")
            boolean matchedGstKeyword = false;
            Matcher gstMatcher = Pattern.compile("(?i)\\b(cgst|sgst|utgst|igst)\\b").matcher(stripped);
            List<int[]> gstSpans = new ArrayList<>();
            List<String> gstTypes = new ArrayList<>();
            while (gstMatcher.find()) {
                gstTypes.add(gstMatcher.group(1).toLowerCase());
                gstSpans.add(new int[]{gstMatcher.start(), gstMatcher.end()});
            }
            if (!gstTypes.isEmpty()) {
                matchedGstKeyword = true;
                for (int k = 0; k < gstTypes.size(); k++) {
                    int segStart = gstSpans.get(k)[0];
                    int segEnd = (k + 1 < gstSpans.size()) ? gstSpans.get(k + 1)[0] : stripped.length();
                    String segment = stripped.substring(segStart, segEnd);
                    BigDecimal val = extractTaxAmountFromRow(segment);
                    if (!isReasonableAmount(val)) continue;
                    switch (gstTypes.get(k)) {
                        case "cgst" -> cgst = (cgst == null) ? val : cgst.add(val);
                        case "sgst" -> sgst = (sgst == null) ? val : sgst.add(val);
                        case "utgst" -> utgst = (utgst == null) ? val : utgst.add(val);
                        case "igst" -> igst = (igst == null) ? val : igst.add(val);
                    }
                }
            }

            if (!matchedGstKeyword && low.matches(".*\\b(total\\s*gst|total\\s*tax|tax\\s*amount|gst\\s*amount|sales\\s*tax|vat|service\\s*tax|gst|tax)\\b.*")) {
                if (low.contains("taxable") || low.contains("inclusive") || low.contains("payable under") || low.contains("included")) {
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

        BigDecimal totalTax = (hasComponent && summedGst.compareTo(BigDecimal.ZERO) > 0)
                ? summedGst.setScale(2, RoundingMode.HALF_UP)
                : (genericTax != null ? genericTax.setScale(2, RoundingMode.HALF_UP) : null);

        return new TaxBreakdown(
                cgst != null ? cgst.setScale(2, RoundingMode.HALF_UP) : null,
                (sgst != null || utgst != null)
                        ? (sgst != null ? sgst : BigDecimal.ZERO).add(utgst != null ? utgst : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
                        : null,
                igst != null ? igst.setScale(2, RoundingMode.HALF_UP) : null,
                totalTax
        );
    }

    /**
     * In tabular Amazon/GST rows like "... 136.19 5% IGST 6.81 143.00", the tax amount is
     * the SECOND-TO-LAST decimal if there are 2+ decimals after the tax keyword (taxAmt, rowTotal).
     */
    private BigDecimal extractTaxAmountFromRow(String strippedLine) {
        int taxIdx = -1;
        Matcher kw = Pattern.compile("(?i)\\b(cgst|sgst|utgst|igst)\\b").matcher(strippedLine);
        if (kw.find()) taxIdx = kw.end();
        String after = taxIdx >= 0 ? strippedLine.substring(taxIdx) : strippedLine;
        List<BigDecimal> decimals = extractAllDecimalAmounts(after);
        if (decimals.size() >= 2) {
            // Usually [taxAmount, lineTotal] -> taxAmount is the smaller first one!
            BigDecimal first = decimals.get(0);
            BigDecimal last = decimals.get(decimals.size() - 1);
            if (first.compareTo(last) < 0) return first;
        }
        if (!decimals.isEmpty()) return decimals.get(0);
        return extractLastAmountFromLine(after, false);
    }

    private BigDecimal extractTotal(String[] lines, BigDecimal subtotal, BigDecimal tax) {
        record Candidate(BigDecimal amount, int score, int lineIdx) {}
        List<Candidate> candidates = new ArrayList<>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String low = line.toLowerCase();

            if (low.matches(".*\\b(sub\\s*-?\\s*total|total\\s*qty|total\\s*quantity|total\\s*items?|total\\s*units?|total\\s*weight|total\\s*tax|total\\s*gst|total\\s*discount|total\\s*savings|savings|round\\s*off|gstin|phone|mobile|tel|pincode|zip|hsn|sac|tax\\s*rate|tax\\s*type)\\b.*")) {
                continue;
            }

            int baseScore = 0;
            if (low.matches(".*\\b(grand\\s*total|net\\s*payable|total\\s*payable|amount\\s*payable|amount\\s*due|balance\\s*due|final\\s*total|bill\\s*amount|total\\s*due|invoice\\s*total|invoice\\s*value)\\b.*")) {
                baseScore = 100;
            } else if (low.matches(".*\\b(total\\s*amount|amount\\s*paid|net\\s*total|gross\\s*total|total\\s*inr|total\\s*usd|paid\\s*amount|payable)\\b.*")) {
                baseScore = 85;
            } else if (low.matches(".*\\btotal\\b.*")) {
                baseScore = 65;
            }

            if (baseScore > 0) {
                BigDecimal val = extractLastAmountFromLine(line, true);
                if (isReasonableAmount(val)) {
                    int score = baseScore;
                    if (i >= lines.length / 2) score += 8;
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

        if (subtotal != null && tax != null) {
            return subtotal.add(tax).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal maxVal = null;
        int startIdx = (int) (lines.length * 0.35);
        for (int i = startIdx; i < lines.length; i++) {
            for (BigDecimal val : extractAllDecimalAmounts(lines[i])) {
                if (isReasonableAmount(val) && (maxVal == null || val.compareTo(maxVal) > 0)) {
                    maxVal = val;
                }
            }
        }
        return maxVal != null ? maxVal.setScale(2, RoundingMode.HALF_UP) : null;
    }

    /**
     * Parses Indian/English "Amount in Words: One Hundred Forty-three only" for cross-validation!
     */
    private BigDecimal extractAmountFromWords(String[] lines) {
        for (int i = 0; i < lines.length; i++) {
            String low = lines[i].toLowerCase();
            if (low.contains("amount in words") || low.contains("total in words")) {
                String candidate = lines[i].replaceFirst("(?i).*?(?:amount|total)\\s+in\\s+words\\s*:?", "").trim();
                BigDecimal parsed = wordsToNumber(candidate);
                if (parsed != null && parsed.compareTo(BigDecimal.ZERO) > 0) {
                    return parsed;
                }
                for (int j = 1; j <= 2 && (i + j) < lines.length; j++) {
                    parsed = wordsToNumber(lines[i + j].trim());
                    if (parsed != null && parsed.compareTo(BigDecimal.ZERO) > 0) {
                        return parsed;
                    }
                }
            }
        }
        return null;
    }

    private BigDecimal wordsToNumber(String rawWords) {
        if (rawWords == null || rawWords.isBlank()) return null;
        Map<String, Long> small = Map.ofEntries(
                Map.entry("zero", 0L), Map.entry("one", 1L), Map.entry("two", 2L), Map.entry("three", 3L),
                Map.entry("four", 4L), Map.entry("five", 5L), Map.entry("six", 6L), Map.entry("seven", 7L),
                Map.entry("eight", 8L), Map.entry("nine", 9L), Map.entry("ten", 10L), Map.entry("eleven", 11L),
                Map.entry("twelve", 12L), Map.entry("thirteen", 13L), Map.entry("fourteen", 14L), Map.entry("fifteen", 15L),
                Map.entry("sixteen", 16L), Map.entry("seventeen", 17L), Map.entry("eighteen", 18L), Map.entry("nineteen", 19L),
                Map.entry("twenty", 20L), Map.entry("thirty", 30L), Map.entry("forty", 40L), Map.entry("fourty", 40L),
                Map.entry("fifty", 50L), Map.entry("sixty", 60L), Map.entry("seventy", 70L), Map.entry("eighty", 80L),
                Map.entry("ninety", 90L)
        );
        String cleaned = rawWords.toLowerCase().replaceAll("[-,]", " ").replaceAll("[^a-z\\s]", " ");
        String[] tokens = cleaned.split("\\s+");
        long total = 0;
        long current = 0;
        boolean matchedAny = false;
        for (String t : tokens) {
            if (t.isEmpty() || t.equals("and") || t.equals("only") || t.equals("rupees") || t.equals("inr")) continue;
            if (small.containsKey(t)) {
                current += small.get(t);
                matchedAny = true;
            } else if (t.equals("hundred")) {
                current = (current == 0 ? 1 : current) * 100;
                matchedAny = true;
            } else if (t.equals("thousand")) {
                total += (current == 0 ? 1 : current) * 1000;
                current = 0;
                matchedAny = true;
            } else if (t.equals("lakh") || t.equals("lac") || t.equals("lakhs")) {
                total += (current == 0 ? 1 : current) * 100000;
                current = 0;
                matchedAny = true;
            } else if (t.equals("crore") || t.equals("crores")) {
                total += (current == 0 ? 1 : current) * 10000000;
                current = 0;
                matchedAny = true;
            } else if (t.equals("paise") || t.equals("paisa")) {
                break; // stop before paise section for simple whole-number cross-check
            }
        }
        return matchedAny ? BigDecimal.valueOf(total + current) : null;
    }

    private List<BigDecimal> extractAllDecimalAmounts(String line) {
        String clean = line.replaceAll("\\b\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b", " ")
                .replaceAll("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b", " ");
        List<BigDecimal> list = new ArrayList<>();
        Matcher m = DECIMAL_AMOUNT.matcher(clean);
        while (m.find()) {
            BigDecimal v = parseAmount(m.group(1));
            if (v != null && v.compareTo(BigDecimal.ZERO) > 0) {
                list.add(v);
            }
        }
        return list;
    }

    private BigDecimal extractLastAmountFromLine(String line, boolean preferDecimal) {
        List<BigDecimal> decimals = extractAllDecimalAmounts(line);
        if (!decimals.isEmpty()) {
            return decimals.get(decimals.size() - 1);
        }

        String clean = line.replaceAll("\\b\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b", " ")
                .replaceAll("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b", " ")
                .replaceAll("\\d+(?:\\.\\d+)?\\s*%", " ")
                .replaceAll("(?i)\\b\\d+(?:\\.\\d+)?\\s*(?:ml|gm|kg|cm|mm|ltr|pcs|units?|qty|pack)\\b", " ")
                .replaceAll("(?i)\\b[a-z]+\\d+[a-z0-9-]*\\b", " ")
                .replaceAll("(?i)\\b\\d+[a-z]+[a-z0-9-]*\\b", " ");

        if (!preferDecimal) {
            Matcher cur = Pattern.compile("(?:[:=]|₹|INR|RS\\.?|\\$|USD|€|EUR|£|GBP)\\s*([0-9]{1,3}(?:,[0-9]{2,3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)", Pattern.CASE_INSENSITIVE).matcher(clean);
            BigDecimal last = null;
            while (cur.find()) {
                BigDecimal v = parseAmount(cur.group(1));
                if (isReasonableAmount(v)) last = v;
            }
            return last;
        }

        Matcher flex = FLEX_AMOUNT.matcher(clean);
        BigDecimal lastFlex = null;
        while (flex.find()) {
            String raw = flex.group(1) != null ? flex.group(1) : (flex.group(2) != null ? flex.group(2) : flex.group(3));
            BigDecimal v = parseAmount(raw);
            if (isReasonableAmount(v)) lastFlex = v;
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

    private String extractInvoiceNo(String[] lines) {
        // Priority 1: Explicit Invoice / Bill / Receipt Number (NEVER return Order ID when Invoice No exists!)
        for (String line : lines) {
            Matcher m = PRIMARY_INVOICE_NO.matcher(line);
            while (m.find()) {
                String candidate = m.group(1).trim().replaceAll("[,;:.]+$", "");
                if (isValidRefCode(candidate)) return candidate;
            }
        }
        // Priority 2: Order ID / Txn ID / Ref No
        for (String line : lines) {
            Matcher m = SECONDARY_ORDER_NO.matcher(line);
            while (m.find()) {
                String candidate = m.group(1).trim().replaceAll("[,;:.]+$", "");
                if (isValidRefCode(candidate)) return candidate;
            }
        }
        return null;
    }

    private boolean isValidRefCode(String candidate) {
        String low = candidate.toLowerCase();
        return !INVOICE_STOP_WORDS.contains(low)
                && candidate.length() >= 3
                && candidate.chars().anyMatch(Character::isDigit);
    }

    private String extractPaymentMode(String text, String[] lines) {
        // Priority 1: Explicit "Mode of Payment: ..." or "Mode : ..." label
        for (String line : lines) {
            String low = line.toLowerCase().trim();
            if (low.contains("mode of payment") || low.contains("payment mode") || low.contains("payment method")
                    || low.matches("^mode\\s*:.*")) {
                if (low.contains("upi") || low.contains("gpay") || low.contains("google pay") || low.contains("phonepe") || low.contains("paytm")) return "UPI";
                if (low.contains("net banking") || low.contains("netbanking") || low.contains("neft") || low.contains("rtgs") || low.contains("imps")) return "NET_BANKING";
                if (low.contains("card") || low.contains("visa") || low.contains("mastercard") || low.contains("rupay")) return "CARD";
                if (low.contains("wallet") || low.contains("amazon pay")) return "WALLET";
                if (low.contains("cash")) return "CASH";
            }
        }
        // Priority 2: Keywords in full text (ignoring "Cash Memo" header boilerplate!)
        String lower = text.toLowerCase().replace("cash memo", " ");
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
        if (lower.matches("(?s).*\\b(paid\\s*by\\s*cash|cash\\s*tendered|payment\\s*in\\s*cash|\\bcash\\s*paid\\b)\\b.*")) {
            return "CASH";
        }
        return null;
    }
}
