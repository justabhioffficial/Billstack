package com.billstack.ocr;

import com.billstack.dto.OcrResultDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ReceiptTextParserTest {

    private final ReceiptTextParser parser = new ReceiptTextParser();

    @Test
    @DisplayName("Indian GST invoice extracts Grand Total (not Subtotal) and sums CGST+SGST (not 9% rate)")
    void testIndianGstInvoice() {
        String text = """
                TAX INVOICE
                Amazon Web Services India Pvt Ltd
                GSTIN: 27AABCU9603R1ZM
                Invoice No: AWS-2026-88412
                Invoice Date: 24/12/2026
                Due Date: 31/12/2026
                Subtotal: Rs. 2,000.00
                CGST @ 9%: Rs. 180.00
                SGST @ 9%: Rs. 180.00
                Total GST: Rs. 360.00
                Grand Total: Rs. 2,360.00
                Paid by Credit Card ending 4242
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Amazon Web Services", result.getVendorName());
        assertEquals(LocalDate.of(2026, 12, 24), result.getReceiptDate());
        assertEquals(new BigDecimal("2360.00"), result.getTotalAmount());
        assertEquals(new BigDecimal("360.00"), result.getTaxAmount());
        assertEquals("AWS-2026-88412", result.getReceiptNumber());
        assertEquals("CARD", result.getPaymentMode());
        assertEquals("INR", result.getCurrency());
        assertTrue(result.getOverallConfidence().doubleValue() >= 92.0);
    }

    @Test
    @DisplayName("Ignores Subtotal, Total Qty, and GSTIN; detects UPI and IGST accurately")
    void testIgstAndUpiInvoice() {
        String text = """
                Swiggy Limited
                Order ID: SWG-992014
                Date: 15 Dec 2026
                Total Qty: 4
                Sub-total: 500.00
                IGST (5%): 25.00
                Net Payable: ₹525.00
                Payment via PhonePe UPI user@ybl
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Swiggy", result.getVendorName());
        assertEquals(LocalDate.of(2026, 12, 15), result.getReceiptDate());
        assertEquals(new BigDecimal("525.00"), result.getTotalAmount());
        assertEquals(new BigDecimal("25.00"), result.getTaxAmount());
        assertEquals("SWG-992014", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
        assertEquals("INR", result.getCurrency());
    }

    @Test
    @DisplayName("Does not fabricate payment mode CASH or date when absent, handles USD invoices")
    void testUsdInvoiceNoFakeDefaults() {
        String text = """
                Cloudflare Inc
                Invoice #CF-10421
                Total Due: $25.00
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Cloudflare", result.getVendorName());
        assertEquals(new BigDecimal("25.00"), result.getTotalAmount());
        assertEquals("CF-10421", result.getReceiptNumber());
        assertEquals("USD", result.getCurrency());
        assertNull(result.getPaymentMode(), "Must not fabricate CASH when no payment mode is present");
        assertNull(result.getReceiptDate(), "Must not fabricate today's date when absent");
    }

    @Test
    @DisplayName("Handles 2-digit year and ignores Invoice Date word as invoice number")
    void testTwoDigitYearAndStopWords() {
        String text = """
                Sunrise Coffee Roasters
                Invoice Date: 05/09/26
                Bill No: SR-441
                Total Items: 3
                Amount Paid: ₹ 420.00
                Paid by Cash
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Sunrise Coffee Roasters", result.getVendorName());
        assertEquals(LocalDate.of(2026, 9, 5), result.getReceiptDate());
        assertEquals(new BigDecimal("420.00"), result.getTotalAmount());
        assertEquals("SR-441", result.getReceiptNumber());
        assertEquals("CASH", result.getPaymentMode());
    }
}
