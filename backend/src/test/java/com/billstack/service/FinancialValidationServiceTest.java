package com.billstack.service;

import com.billstack.dto.FinancialValidationResult;
import com.billstack.dto.OcrResultDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FinancialValidationServiceTest {

    private final FinancialValidationService validator = new FinancialValidationService();

    private OcrResultDto baseValidReceipt() {
        OcrResultDto dto = new OcrResultDto();
        dto.setVendorName("NextGen Digital");
        dto.setReceiptDate(LocalDate.of(2026, 12, 25));
        dto.setTotalAmount(new BigDecimal("5900.00"));
        dto.setCurrency("INR");
        dto.setOcrEngine("TESSERACT");
        dto.setOcrEngineConfidence(new BigDecimal("92.50"));
        dto.setFieldConfidences(Map.of(
                "vendor", new BigDecimal("95.00"),
                "date", new BigDecimal("96.00"),
                "total", new BigDecimal("99.50")
        ));
        return dto;
    }

    @Test
    @DisplayName("Clean CGST + SGST invoice passes with VALID and zero false warnings")
    void testValidCgstSgstInvoice() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("5000.00"));
        dto.setCgstAmount(new BigDecimal("450.00"));
        dto.setSgstAmount(new BigDecimal("450.00"));
        dto.setTaxAmount(new BigDecimal("900.00"));
        dto.setReceiptNumber("INV-2026-0491");
        dto.setPaymentMode("UPI");

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
        assertEquals("COMPLETED", res.getRecommendedOcrStatus());
        assertTrue(res.getIssues().isEmpty());
    }

    @Test
    @DisplayName("Clean IGST invoice passes with VALID")
    void testValidIgstInvoice() {
        OcrResultDto dto = baseValidReceipt();
        dto.setVendorName("Amazon");
        dto.setSubtotalAmount(new BigDecimal("136.19"));
        dto.setIgstAmount(new BigDecimal("6.81"));
        dto.setTaxAmount(new BigDecimal("6.81"));
        dto.setTotalAmount(new BigDecimal("143.00"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
        assertEquals("COMPLETED", res.getRecommendedOcrStatus());
        assertTrue(res.getIssues().isEmpty());
    }

    @Test
    @DisplayName("Clean receipt without GST, invoice number, or payment mode passes with ZERO false warning")
    void testReceiptWithoutGstOrOptionalFields() {
        OcrResultDto dto = baseValidReceipt();
        dto.setVendorName("Local Tea Stall");
        dto.setTotalAmount(new BigDecimal("120.00"));
        dto.setTaxAmount(null);
        dto.setReceiptNumber(null);
        dto.setPaymentMode(null);

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
        assertEquals("COMPLETED", res.getRecommendedOcrStatus());
        assertTrue(res.getIssues().isEmpty());
    }

    @Test
    @DisplayName("GST-inclusive invoice balances cleanly")
    void testInclusiveGstInvoice() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("1000.00"));
        dto.setTaxAmount(new BigDecimal("152.54"));
        dto.setTotalAmount(new BigDecimal("1000.00"));
        dto.setTaxInclusive(true);

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
        assertEquals("COMPLETED", res.getRecommendedOcrStatus());
    }

    @Test
    @DisplayName("Exclusive GST with discount and additional charges balances cleanly")
    void testDiscountAndAdditionalCharges() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("5000.00"));
        dto.setTaxAmount(new BigDecimal("900.00"));
        dto.setDiscountAmount(new BigDecimal("200.00"));
        dto.setAdditionalCharges(new BigDecimal("50.00"));
        dto.setTotalAmount(new BigDecimal("5750.00"));
        dto.setTaxInclusive(false);

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
        assertEquals("COMPLETED", res.getRecommendedOcrStatus());
    }

    @Test
    @DisplayName("Rounding tolerance within 1.00 is accepted")
    void testRoundingTolerance() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("5000.00"));
        dto.setTaxAmount(new BigDecimal("900.40"));
        dto.setTotalAmount(new BigDecimal("5900.00"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
    }

    @Test
    @DisplayName("Incorrect total triggers WARNING and NEEDS_REVIEW with exact mismatch explanation")
    void testIncorrectTotalFlagged() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("5000.00"));
        dto.setTaxAmount(new BigDecimal("900.00"));
        dto.setTotalAmount(new BigDecimal("5800.00"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_WARNING, res.getStatus());
        assertEquals("NEEDS_REVIEW", res.getRecommendedOcrStatus());
        assertTrue(res.getSummary().contains("Financial mismatch"));
    }

    @Test
    @DisplayName("Incorrect GST component sum (CGST+SGST != total tax) triggers WARNING")
    void testIncorrectTaxComponentSum() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("5000.00"));
        dto.setCgstAmount(new BigDecimal("450.00"));
        dto.setSgstAmount(new BigDecimal("400.00"));
        dto.setTaxAmount(new BigDecimal("900.00"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_WARNING, res.getStatus());
        assertTrue(res.getSummary().contains("GST components"));
    }

    @Test
    @DisplayName("Both IGST and CGST/SGST on same receipt triggers WARNING")
    void testMixedIgstAndCgstWarning() {
        OcrResultDto dto = baseValidReceipt();
        dto.setCgstAmount(new BigDecimal("450.00"));
        dto.setIgstAmount(new BigDecimal("450.00"));
        dto.setTaxAmount(new BigDecimal("900.00"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_WARNING, res.getStatus());
        assertTrue(res.getSummary().contains("Both IGST and CGST/SGST"));
    }

    @Test
    @DisplayName("Tax >= Total triggers INVALID and NEEDS_REVIEW")
    void testTaxGreaterThanOrEqualTotal() {
        OcrResultDto dto = baseValidReceipt();
        dto.setSubtotalAmount(new BigDecimal("5000.00"));
        dto.setTaxAmount(new BigDecimal("14900.00"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_INVALID, res.getStatus());
        assertEquals("NEEDS_REVIEW", res.getRecommendedOcrStatus());
    }

    @Test
    @DisplayName("Missing required vendor, date, or total triggers INVALID")
    void testMissingRequiredFields() {
        OcrResultDto missingVendor = baseValidReceipt();
        missingVendor.setVendorName("Unknown Vendor");
        assertEquals(FinancialValidationResult.STATUS_INVALID, validator.validateOcrResult(missingVendor).getStatus());

        OcrResultDto missingDate = baseValidReceipt();
        missingDate.setReceiptDate(null);
        assertEquals(FinancialValidationResult.STATUS_INVALID, validator.validateOcrResult(missingDate).getStatus());

        OcrResultDto missingTotal = baseValidReceipt();
        missingTotal.setTotalAmount(null);
        assertEquals(FinancialValidationResult.STATUS_INVALID, validator.validateOcrResult(missingTotal).getStatus());
    }

    @Test
    @DisplayName("Low OCR engine confidence triggers WARNING and NEEDS_REVIEW with real score")
    void testLowEngineConfidenceWarning() {
        OcrResultDto dto = baseValidReceipt();
        dto.setOcrEngineConfidence(new BigDecimal("52.40"));

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_WARNING, res.getStatus());
        assertEquals("NEEDS_REVIEW", res.getRecommendedOcrStatus());
        assertTrue(res.getSummary().contains("52.4%"));
    }

    @Test
    @DisplayName("Missing confidence metadata does not falsely reject an otherwise valid receipt")
    void testMissingConfidenceMetadata() {
        OcrResultDto dto = baseValidReceipt();
        dto.setOcrEngineConfidence(null);
        dto.setFieldConfidences(null);

        FinancialValidationResult res = validator.validateOcrResult(dto);
        assertEquals(FinancialValidationResult.STATUS_VALID, res.getStatus());
        assertEquals("COMPLETED", res.getRecommendedOcrStatus());
    }

    @Test
    @DisplayName("Future receipt date and unsupported currency are flagged")
    void testFutureDateAndUnsupportedCurrency() {
        OcrResultDto future = baseValidReceipt();
        future.setReceiptDate(LocalDate.now().plusDays(10));
        assertEquals(FinancialValidationResult.STATUS_WARNING, validator.validateOcrResult(future).getStatus());

        OcrResultDto badCur = baseValidReceipt();
        badCur.setCurrency("XYZ");
        assertEquals(FinancialValidationResult.STATUS_WARNING, validator.validateOcrResult(badCur).getStatus());
    }

    @Test
    @DisplayName("Malformed null OCR response is handled safely as INVALID")
    void testMalformedNullOcr() {
        FinancialValidationResult res = validator.validateOcrResult(null);
        assertEquals(FinancialValidationResult.STATUS_INVALID, res.getStatus());
        assertEquals("NEEDS_REVIEW", res.getRecommendedOcrStatus());
    }
}
