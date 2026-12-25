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

    @Test
    @DisplayName("Amazon.in Tax Invoice extracts exact vendor, date, total, IGST, invoice number, and UPI")
    void testAmazonInTaxInvoice() {
        String text = """
                amazon.in
                Tax Invoice/Bill of Supply/Cash Memo
                (Original for Recipient)
                Sold By : Billing Address :
                RK WORLDINFOCOM PRIVATE LIMITED Abhishek singh
                PAN No: AAECR0564M Chandigarh university gate no.02
                GST Registration No: 06AAECR0564M1Z7 MORINDA, PUNJAB, 140413
                Order Number: 403-1728744-6907544 Invoice Number : DEL5-6864631
                Order Date: 29.11.2026 Invoice Details : HR-DEL5-1293787125-2627
                Invoice Date : 30.11.2026
                Sl. Description Unit Price Qty Net Amount Tax Rate Tax Type Tax Amount Total Amount
                1 Hair & Care Almond Vitamin E Hair Oil 500ml ₹136.19 1 ₹136.19 5% IGST ₹6.81 ₹143.00
                TOTAL: ₹6.81 ₹143.00
                Amount in Words:
                One Hundred Forty-three only
                For RK WORLDINFOCOM PRIVATE LIMITED:
                Authorized Signatory
                Whether tax is payable under reverse charge - No
                Payment Transaction ID: TXN99123 Date & Time: 30/11/2026, 18:13:33 Invoice Value: 143.00 Mode of Payment: UPI
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Amazon", result.getVendorName());
        assertEquals(LocalDate.of(2026, 11, 30), result.getReceiptDate());
        assertEquals(new BigDecimal("143.00"), result.getTotalAmount());
        assertEquals(new BigDecimal("6.81"), result.getTaxAmount());
        assertEquals("DEL5-6864631", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
        assertEquals("INR", result.getCurrency());
        assertTrue(result.getOverallConfidence().doubleValue() >= 92.0);
    }

    @Test
    @DisplayName("Does not truncate 4+ digit unformatted amounts (regression: 1758.20 must never become 758.20)")
    void testUnformattedFourDigitAmountRegression() {
        String text = """
                Croma Electronics
                Invoice No: CRM-2026-901
                Invoice Date: 18/12/2026
                Subtotal: 1490.00
                Total GST: 268.20
                GRAND TOTAL: ₹ 1758.20
                Paid by Credit Card
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals(new BigDecimal("1758.20"), result.getTotalAmount());
        assertEquals(new BigDecimal("268.20"), result.getTaxAmount());
        assertEquals("CRM-2026-901", result.getReceiptNumber());
        assertEquals("CARD", result.getPaymentMode());
        assertEquals(LocalDate.of(2026, 12, 18), result.getReceiptDate());
    }

    @Test
    @DisplayName("Prefers Invoice Date over Order Date when both appear on the same line")
    void testOrderDateAndInvoiceDateSameLine() {
        String text = """
                Flipkart Wholesale
                Order Date: 28.11.2026 Invoice Date: 30.11.2026
                Invoice No: FKT-55412
                CGST 9% 180.00 SGST 9% 180.00
                Grand Total: ₹2,360.00
                Payment Mode: Net Banking
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Flipkart", result.getVendorName());
        assertEquals(LocalDate.of(2026, 11, 30), result.getReceiptDate());
        assertEquals(new BigDecimal("360.00"), result.getTaxAmount());
        assertEquals(new BigDecimal("2360.00"), result.getTotalAmount());
        assertEquals("FKT-55412", result.getReceiptNumber());
        assertEquals("NET_BANKING", result.getPaymentMode());
    }

    @Test
    @DisplayName("Handles multi-line TOTAL row and Amount in Words cross-check")
    void testSplitTotalRowAndAmountInWords() {
        String text = """
                amazon.in
                Tax Invoice/Bill of Supply/Cash Memo
                Sold By: RK WORLDINFOCOM PRIVATE LIMITED
                Invoice Number: DEL5-777888
                Invoice Date: 12.12.2026
                TOTAL:
                ₹18.00 ₹218.00
                Amount in Words:
                Two Hundred Eighteen only
                Mode of Payment: UPI
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Amazon", result.getVendorName());
        assertEquals(LocalDate.of(2026, 12, 12), result.getReceiptDate());
        assertEquals(new BigDecimal("218.00"), result.getTotalAmount());
        assertEquals(new BigDecimal("18.00"), result.getTaxAmount());
        assertEquals("DEL5-777888", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
    }

    @Test
    @DisplayName("NextGen Digital camera receipt extracts exact vendor, date, total, CGST+SGST, Invoice No. :, and UPI")
    void testNextGenDigitalReceipt() {
        String text = """
                N NextGen Digital
                Grow. Engage. Convert.
                Digital Marketing Agency
                SCO 118, Sector 17-C, Chandigarh - 160017
                GSTIN: 04ABCDE1234F1Z5
                TAX INVOICE
                Invoice No. : INV-2026-0491
                Invoice Date : 25-12-2026
                Place of Supply : Chandigarh (04)
                # Description Qty Rate (₹) Amount (₹)
                1 Social Media Marketing 1 5,000.00 5,000.00
                Services
                Subtotal : ₹5,000.00
                CGST (9%) : ₹450.00
                SGST (9%) : ₹450.00
                Total : ₹5,900.00
                Amount in Words:
                Rupees Five Thousand Nine Hundred Only
                Payment Details:
                Mode : UPI (Google Pay)
                UTR/Ref No. : 428735649281
                Payment Date: 25-12-2026, 14:32 PM
                Thank you for your business!
                For NextGen Digital
                Authorized Signatory
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("NextGen Digital", result.getVendorName());
        assertEquals(LocalDate.of(2026, 12, 25), result.getReceiptDate());
        assertEquals(new BigDecimal("5900.00"), result.getTotalAmount());
        assertEquals(new BigDecimal("900.00"), result.getTaxAmount());
        assertEquals("INV-2026-0491", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
        assertEquals("INR", result.getCurrency());
        assertTrue(result.getOverallConfidence().doubleValue() >= 90.0);
    }

    @Test
    @DisplayName("Preserves suspicious extracted tax for validation instead of silently altering numbers, heals ₹ symbol prefix")
    void testTesseractRupeeMisreadHealing() {
        String text = """
                N NextGen Digital
                GSTIN: 04ABCDE1234F1Z5
                Invoice No. : INV-2026-0491
                Invoice Date : 25-12-2026
                Subtotal : €5,000.00
                CGST (9%) : 7450.00
                SGST (9%) : 7450.00
                Total : 75,900.00
                Amount in Words:
                Rupees Five Thousand Nine Hundred Only
                Mode : UPI (Google Pay)
                For NextGen Digital
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("NextGen Digital", result.getVendorName());
        assertEquals(new BigDecimal("5000.00"), result.getSubtotalAmount());
        assertEquals(new BigDecimal("5900.00"), result.getTotalAmount());
        // Must NEVER silently fabricate tax = total - subtotal; preserve raw parsed tax so FinancialValidationService flags it!
        assertEquals(new BigDecimal("14900.00"), result.getTaxAmount());
        assertEquals("INV-2026-0491", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
        assertEquals("INR", result.getCurrency());
    }

    @Test
    @DisplayName("Never extracts '5' from '5%' or 'DEL5' or '500ml' as total; reads Invoice Value and Amount in Words")
    void testPercentageAndCodeNeverBecomeTotalRegression() {
        String text = """
                amazon.in
                Tax Invoice/Bill of Supply/Cash Memo
                Sold By: RK WORLDINFOCOM PRIVATE LIMITED
                Invoice Number: DEL5-6864631
                Invoice Date: 30.11.2026
                1 Hair & Care Hair Oil 500ml Total Tax Rate: 5%
                Amount in Words:
                One Hundred Forty-three only
                Invoice Value: 143.00 Mode of Payment: UPI
                """;

        OcrResultDto result = parser.parseText(text);
        assertEquals("Amazon", result.getVendorName());
        assertEquals(new BigDecimal("143.00"), result.getTotalAmount());
        assertEquals("DEL5-6864631", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
    }
}
