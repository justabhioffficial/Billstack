package com.billstack.ocr;

import com.billstack.dto.OcrResultDto;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PaddleOCRServicePdfBoxTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Pure-Java Apache PDFBox extracts exact fields from an Amazon.in digital PDF")
    void testPdfBoxExtractsAmazonInvoice() throws Exception {
        File pdfFile = tempDir.resolve("amazon_invoice.pdf").toFile();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                cs.setLeading(14f);
                cs.newLineAtOffset(40, 780);
                String[] lines = {
                        "amazon.in",
                        "Tax Invoice/Bill of Supply/Cash Memo (Original for Recipient)",
                        "Sold By: RK WORLDINFOCOM PRIVATE LIMITED",
                        "Order Number: 403-1728744-6907544   Invoice Number: DEL5-6864631",
                        "Order Date: 29.11.2026   Invoice Date: 30.11.2026",
                        "1 Hair & Care Almond Hair Oil 500ml   Rs. 136.19   1   Rs. 136.19   5%   IGST   Rs. 6.81   Rs. 143.00",
                        "TOTAL: Rs. 6.81 Rs. 143.00",
                        "Amount in Words: One Hundred Forty-three only",
                        "Mode of Payment: UPI"
                };
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(pdfFile);
        }

        ReceiptTextParser parser = new ReceiptTextParser();
        PaddleOCRService service = new PaddleOCRService(
                parser,
                new MockOCRService(parser),
                "auto"
        );

        OcrResultDto result = service.extractWithPdfBox(pdfFile);
        assertNotNull(result);
        assertEquals("Amazon", result.getVendorName());
        assertEquals(LocalDate.of(2026, 11, 30), result.getReceiptDate());
        assertEquals(new BigDecimal("143.00"), result.getTotalAmount());
        assertEquals(new BigDecimal("6.81"), result.getTaxAmount());
        assertEquals("DEL5-6864631", result.getReceiptNumber());
        assertEquals("UPI", result.getPaymentMode());
        assertEquals("INR", result.getCurrency());
        assertTrue(result.getOverallConfidence().doubleValue() >= 90.0);
    }

    @Test
    @DisplayName("Auto provider never fabricates Reliance Digital mock data on unreadable input")
    void testNoFakeMockFallbackInAutoMode() {
        ReceiptTextParser parser = new ReceiptTextParser();
        PaddleOCRService service = new PaddleOCRService(
                parser,
                new MockOCRService(parser),
                "auto"
        );

        byte[] invalidBytes = new byte[]{1, 2, 3, 4};
        OcrResultDto result = service.processReceipt(new ByteArrayInputStream(invalidBytes), "corrupt.pdf");

        assertNotNull(result);
        assertNotEquals("Reliance Digital", result.getVendorName());
        assertNull(result.getTotalAmount());
        assertNull(result.getReceiptNumber());
        assertEquals(0, BigDecimal.ZERO.compareTo(result.getOverallConfidence()));
    }
}
