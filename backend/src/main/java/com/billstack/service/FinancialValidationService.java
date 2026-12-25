package com.billstack.service;

import com.billstack.dto.FinancialValidationResult;
import com.billstack.dto.OcrResultDto;
import com.billstack.entity.Receipt;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic backend financial validation engine for Dhanvarya receipts.
 * Uses BigDecimal arithmetic with documented rounding tolerances:
 * - Total reconciliation tolerance: 1.00 (handles commercial invoice round-off)
 * - GST component sum tolerance: 0.10 (handles CGST/SGST half-paisa rounding)
 *
 * NEVER modifies extracted financial values to force calculations to balance.
 * Optional fields (invoice number, payment mode, GST on non-GST receipts)
 * never trigger false warnings when legitimately absent.
 */
@Service
public class FinancialValidationService {

    public static final BigDecimal TOTAL_ROUNDING_TOLERANCE = new BigDecimal("1.00");
    public static final BigDecimal GST_COMPONENT_TOLERANCE = new BigDecimal("0.10");
    public static final BigDecimal MAX_REASONABLE_AMOUNT = new BigDecimal("100000000.00");
    public static final BigDecimal MIN_ENGINE_CONFIDENCE = new BigDecimal("65.00");
    public static final BigDecimal MIN_REQUIRED_FIELD_CONFIDENCE = new BigDecimal("70.00");

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of(
            "INR", "USD", "EUR", "GBP", "AED", "SGD", "CAD", "AUD", "JPY"
    );

    public FinancialValidationResult validateOcrResult(OcrResultDto ocr) {
        if (ocr == null) {
            FinancialValidationResult res = new FinancialValidationResult();
            res.addIssue("total", FinancialValidationResult.STATUS_INVALID,
                    "OCR extraction returned no data. Please enter receipt details manually.");
            return res;
        }
        return validateInternal(
                ocr.getVendorName(),
                ocr.getReceiptDate(),
                ocr.getTotalAmount(),
                ocr.getSubtotalAmount(),
                ocr.getTaxAmount(),
                ocr.getCgstAmount(),
                ocr.getSgstAmount(),
                ocr.getIgstAmount(),
                ocr.getDiscountAmount(),
                ocr.getAdditionalCharges(),
                ocr.getTaxInclusive(),
                ocr.getCurrency(),
                ocr.getOcrEngineConfidence(),
                ocr.getFieldConfidences(),
                true
        );
    }

    public FinancialValidationResult validateReceipt(Receipt r, boolean checkEngineConfidence) {
        return validateInternal(
                r.getVendorName(),
                r.getReceiptDate(),
                r.getTotalAmount(),
                r.getSubtotalAmount(),
                r.getTaxAmount(),
                r.getCgstAmount(),
                r.getSgstAmount(),
                r.getIgstAmount(),
                r.getDiscountAmount(),
                r.getAdditionalCharges(),
                r.getTaxInclusive(),
                r.getCurrency(),
                checkEngineConfidence ? r.getOcrEngineConfidence() : null,
                null,
                checkEngineConfidence
        );
    }

    private FinancialValidationResult validateInternal(
            String vendorName,
            LocalDate receiptDate,
            BigDecimal totalAmount,
            BigDecimal subtotalAmount,
            BigDecimal taxAmount,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal igstAmount,
            BigDecimal discountAmount,
            BigDecimal additionalCharges,
            Boolean taxInclusive,
            String currency,
            BigDecimal ocrEngineConfidence,
            Map<String, BigDecimal> fieldConfidences,
            boolean isOcrPhase
    ) {
        FinancialValidationResult result = new FinancialValidationResult();
        String cur = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : "INR";

        // 1. Currency validation
        if (!SUPPORTED_CURRENCIES.contains(cur)) {
            result.addIssue("currency", FinancialValidationResult.STATUS_WARNING,
                    "Unrecognized currency code '" + cur + "'. Please verify.");
        }

        // 2. Required field: Vendor name
        if (vendorName == null || vendorName.trim().isEmpty()
                || "Unknown Vendor".equalsIgnoreCase(vendorName.trim())
                || vendorName.trim().length() < 2) {
            result.addIssue("vendor", FinancialValidationResult.STATUS_INVALID,
                    "Vendor / business name is missing or could not be identified.");
        } else {
            result.markFieldValid("vendor");
        }

        // 3. Required field: Invoice / Receipt date
        if (receiptDate == null) {
            result.addIssue("date", FinancialValidationResult.STATUS_INVALID,
                    "Receipt date is missing or could not be parsed.");
        } else if (receiptDate.getYear() < 2000) {
            result.addIssue("date", FinancialValidationResult.STATUS_INVALID,
                    "Receipt date (" + receiptDate + ") appears too old. Please verify.");
        } else if (receiptDate.isAfter(LocalDate.now().plusDays(1))) {
            result.addIssue("date", FinancialValidationResult.STATUS_WARNING,
                    "Receipt date (" + receiptDate + ") is in the future. Please verify.");
        } else {
            result.markFieldValid("date");
        }

        // 4. Required field: Total payable amount
        if (totalAmount == null) {
            result.addIssue("total", FinancialValidationResult.STATUS_INVALID,
                    "Total payable amount is missing or could not be extracted.");
        } else if (totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            result.addIssue("total", FinancialValidationResult.STATUS_INVALID,
                    "Total payable amount must be greater than zero.");
        } else if (totalAmount.compareTo(MAX_REASONABLE_AMOUNT) > 0) {
            result.addIssue("total", FinancialValidationResult.STATUS_WARNING,
                    "Total amount (" + fmt(cur, totalAmount) + ") is unusually large. Please verify.");
        } else {
            result.markFieldValid("total");
        }

        // 5. Non-negative checks for optional financial components
        checkNonNegative(result, "subtotal", "Subtotal", subtotalAmount);
        checkNonNegative(result, "tax", "Tax / GST", taxAmount);
        checkNonNegative(result, "cgst", "CGST", cgstAmount);
        checkNonNegative(result, "sgst", "SGST", sgstAmount);
        checkNonNegative(result, "igst", "IGST", igstAmount);
        checkNonNegative(result, "discount", "Discount", discountAmount);
        checkNonNegative(result, "additionalCharges", "Additional charges", additionalCharges);

        // 6. Tax sanity vs total
        if (taxAmount != null && totalAmount != null && totalAmount.compareTo(BigDecimal.ZERO) > 0) {
            if (taxAmount.compareTo(totalAmount) >= 0) {
                result.addIssue("tax", FinancialValidationResult.STATUS_INVALID,
                        "Tax amount (" + fmt(cur, taxAmount) + ") cannot equal or exceed total (" + fmt(cur, totalAmount) + ").");
            } else {
                result.markFieldValid("tax");
            }
        }

        // 7. GST component reconciliation (CGST + SGST + IGST == total GST)
        boolean hasCgst = cgstAmount != null && cgstAmount.compareTo(BigDecimal.ZERO) > 0;
        boolean hasSgst = sgstAmount != null && sgstAmount.compareTo(BigDecimal.ZERO) > 0;
        boolean hasIgst = igstAmount != null && igstAmount.compareTo(BigDecimal.ZERO) > 0;

        if (hasIgst && (hasCgst || hasSgst)) {
            result.addIssue("tax", FinancialValidationResult.STATUS_WARNING,
                    "Both IGST and CGST/SGST were detected on this receipt. Please verify intrastate vs interstate GST.");
        }

        if ((hasCgst || hasSgst || hasIgst) && taxAmount != null && taxAmount.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal sum = nz(cgstAmount).add(nz(sgstAmount)).add(nz(igstAmount));
            BigDecimal diff = sum.subtract(taxAmount).abs();
            if (diff.compareTo(GST_COMPONENT_TOLERANCE) > 0) {
                result.addIssue("tax", FinancialValidationResult.STATUS_WARNING,
                        "GST components (CGST+SGST+IGST = " + fmt(cur, sum)
                                + ") do not match total tax (" + fmt(cur, taxAmount) + ").");
            }
        }

        // 8. Total reconciliation (supports BOTH GST-exclusive and GST-inclusive invoices!)
        if (subtotalAmount != null && subtotalAmount.compareTo(BigDecimal.ZERO) > 0
                && totalAmount != null && totalAmount.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal tax = nz(taxAmount);
            BigDecimal discount = nz(discountAmount);
            BigDecimal charges = nz(additionalCharges);

            BigDecimal expectedExclusive = subtotalAmount.add(tax).subtract(discount).add(charges)
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal expectedInclusive = subtotalAmount.subtract(discount).add(charges)
                    .setScale(2, RoundingMode.HALF_UP);

            BigDecimal diffExcl = expectedExclusive.subtract(totalAmount).abs();
            BigDecimal diffIncl = expectedInclusive.subtract(totalAmount).abs();

            boolean matches;
            if (Boolean.TRUE.equals(taxInclusive)) {
                matches = diffIncl.compareTo(TOTAL_ROUNDING_TOLERANCE) <= 0;
            } else if (Boolean.FALSE.equals(taxInclusive)) {
                matches = diffExcl.compareTo(TOTAL_ROUNDING_TOLERANCE) <= 0;
            } else {
                // Tax mode not explicitly printed -> accept whichever formula balances cleanly
                matches = diffExcl.compareTo(TOTAL_ROUNDING_TOLERANCE) <= 0
                        || diffIncl.compareTo(TOTAL_ROUNDING_TOLERANCE) <= 0;
            }

            if (!matches) {
                result.addIssue("total", FinancialValidationResult.STATUS_WARNING,
                        "Financial mismatch: Subtotal (" + fmt(cur, subtotalAmount) + ")"
                                + (tax.compareTo(BigDecimal.ZERO) > 0 ? " + Tax (" + fmt(cur, tax) + ")" : "")
                                + (discount.compareTo(BigDecimal.ZERO) > 0 ? " - Discount (" + fmt(cur, discount) + ")" : "")
                                + (charges.compareTo(BigDecimal.ZERO) > 0 ? " + Charges (" + fmt(cur, charges) + ")" : "")
                                + " = " + fmt(cur, expectedExclusive)
                                + ", differs from Total (" + fmt(cur, totalAmount) + ") by " + fmt(cur, diffExcl) + ".");
            }
        }

        // 9. Actual OCR engine confidence check (only during OCR phase, never confused with optional fields!)
        if (isOcrPhase && ocrEngineConfidence != null && ocrEngineConfidence.compareTo(BigDecimal.ZERO) > 0
                && ocrEngineConfidence.compareTo(MIN_ENGINE_CONFIDENCE) < 0) {
            result.addIssue("ocr", FinancialValidationResult.STATUS_WARNING,
                    "OCR engine reported low text clarity (" + ocrEngineConfidence.setScale(1, RoundingMode.HALF_UP)
                            + "%). Please verify extracted values against the receipt image.");
        }

        // 10. Per-field confidence checks ONLY on REQUIRED fields (optional fields never cause false warnings!)
        if (isOcrPhase && fieldConfidences != null) {
            for (String reqField : new String[]{"vendor", "date", "total"}) {
                BigDecimal conf = fieldConfidences.get(reqField);
                if (conf != null && conf.compareTo(BigDecimal.ZERO) > 0
                        && conf.compareTo(MIN_REQUIRED_FIELD_CONFIDENCE) < 0) {
                    result.addIssue(reqField, FinancialValidationResult.STATUS_WARNING,
                            "Low extraction confidence (" + conf.setScale(0, RoundingMode.HALF_UP)
                                    + "%) on required field '" + reqField + "'. Please verify.");
                }
            }
        }

        return result;
    }

    private void checkNonNegative(FinancialValidationResult result, String field, String label, BigDecimal val) {
        if (val != null && val.compareTo(BigDecimal.ZERO) < 0) {
            result.addIssue(field, FinancialValidationResult.STATUS_INVALID,
                    label + " amount cannot be negative.");
        }
    }

    private BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private String fmt(String currency, BigDecimal v) {
        String sym = switch (currency) {
            case "INR" -> "₹";
            case "USD" -> "$";
            case "EUR" -> "€";
            case "GBP" -> "£";
            default -> currency + " ";
        };
        return sym + v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
