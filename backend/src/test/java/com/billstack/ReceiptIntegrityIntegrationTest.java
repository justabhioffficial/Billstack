package com.billstack;

import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.UnauthorizedException;
import com.billstack.dto.ReceiptDto;
import com.billstack.dto.ReceiptFieldDto;
import com.billstack.dto.UpdateReceiptRequest;
import com.billstack.entity.AuditLog;
import com.billstack.entity.User;
import com.billstack.repository.AuditLogRepository;
import com.billstack.repository.UserRepository;
import com.billstack.service.ReceiptService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("dev")
class ReceiptIntegrityIntegrationTest {

    @Autowired
    private ReceiptService receiptService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    private User createUser(String prefix) {
        User u = new User();
        u.setEmail(prefix + "_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");
        u.setName("Test " + prefix);
        u.setPasswordHash("hashed");
        u.setRole("USER");
        u.setEmailVerified(true);
        return userRepository.save(u);
    }

    private byte[] createPdf(String... lines) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                cs.setLeading(14f);
                cs.newLineAtOffset(40, 780);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    @DisplayName("Valid digital PDF saves structured GST breakdown with VALID status and ZERO false warning")
    void testValidPdfZeroFalseWarning() throws Exception {
        User user = createUser("validpdf");
        byte[] pdf = createPdf(
                "NextGen Digital",
                "TAX INVOICE",
                "Invoice No. : INV-TEST-1001",
                "Invoice Date : 25-12-2026",
                "Subtotal : Rs. 5,000.00",
                "CGST (9%) : Rs. 450.00",
                "SGST (9%) : Rs. 450.00",
                "Total : Rs. 5,900.00",
                "Amount in Words: Rupees Five Thousand Nine Hundred Only",
                "Mode : UPI (Google Pay)",
                "For NextGen Digital"
        );
        MockMultipartFile file = new MockMultipartFile("file", "nextgen.pdf", "application/pdf", pdf);

        ReceiptDto dto = receiptService.uploadAndProcessReceipt(file, user.getId(), "WEB");
        assertEquals("PDFBOX", dto.getOcrEngine());
        assertEquals("VALID", dto.getValidationStatus());
        assertEquals("COMPLETED", dto.getOcrStatus());
        assertTrue(dto.getValidationIssues().isEmpty());
        assertEquals("NextGen Digital", dto.getVendorName());
        assertEquals(new BigDecimal("5000.00"), dto.getSubtotalAmount());
        assertEquals(new BigDecimal("450.00"), dto.getCgstAmount());
        assertEquals(new BigDecimal("450.00"), dto.getSgstAmount());
        assertEquals(new BigDecimal("900.00"), dto.getTaxAmount());
        assertEquals(new BigDecimal("5900.00"), dto.getTotalAmount());
        assertEquals("INV-TEST-1001", dto.getReceiptNumber());
        assertEquals("UPI", dto.getPaymentMode());
    }

    @Test
    @DisplayName("Clean non-GST receipt without optional invoice number is COMPLETED (no false warning)")
    void testCleanNonGstReceiptNoFalseWarning() throws Exception {
        User user = createUser("nongst");
        byte[] pdf = createPdf(
                "Sunrise Coffee Roasters",
                "Date: 20/12/2026",
                "Espresso and Muffin",
                "Total Paid: Rs. 240.00"
        );
        MockMultipartFile file = new MockMultipartFile("file", "coffee.pdf", "application/pdf", pdf);

        ReceiptDto dto = receiptService.uploadAndProcessReceipt(file, user.getId(), "WEB");
        assertEquals("VALID", dto.getValidationStatus());
        assertEquals("COMPLETED", dto.getOcrStatus());
        assertTrue(dto.getValidationIssues().isEmpty());
        assertNull(dto.getPaymentMode(), "Must never fabricate payment mode when absent");
    }

    @Test
    @DisplayName("Manual correction preserves original OCR value, records audit log, and survives reopen")
    void testManualCorrectionPreservesAuditTrail() throws Exception {
        User user = createUser("audit");
        byte[] pdf = createPdf(
                "Acme Services Pvt Ltd",
                "Invoice No: ACM-9901",
                "Invoice Date: 15-12-2026",
                "Total: Rs. 1,000.00"
        );
        MockMultipartFile file = new MockMultipartFile("file", "acme.pdf", "application/pdf", pdf);
        ReceiptDto uploaded = receiptService.uploadAndProcessReceipt(file, user.getId(), "WEB");

        UpdateReceiptRequest req = new UpdateReceiptRequest();
        req.setVendorName("Acme Cloud Services");
        req.setTotalAmount(new BigDecimal("1050.00"));
        req.setTaxAmount(new BigDecimal("50.00"));

        ReceiptDto updated = receiptService.updateReceipt(uploaded.getId(), user.getId(), req);
        assertEquals("Acme Cloud Services", updated.getVendorName());
        assertEquals(user.getId(), updated.getVerifiedBy());
        assertNotNull(updated.getVerifiedAt());

        ReceiptDto reopened = receiptService.getReceiptById(uploaded.getId(), user.getId());
        ReceiptFieldDto vendorField = reopened.getFields().stream()
                .filter(f -> "vendor".equals(f.getFieldName()))
                .findFirst().orElseThrow();
        assertTrue(vendorField.isManuallyCorrected());
        assertEquals("Acme Services Pvt Ltd", vendorField.getOriginalValue());
        assertEquals("Acme Cloud Services", vendorField.getFieldValue());

        List<AuditLog> logs = auditLogRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        assertTrue(logs.stream().anyMatch(l -> "RECEIPT_MANUAL_CORRECTION".equals(l.getAction())
                && l.getDetails().contains("Acme Services Pvt Ltd")));
    }

    @Test
    @DisplayName("Backend strictly rejects invalid financial updates and duplicate receipts, enforces user isolation")
    void testSecurityAndBackendValidation() throws Exception {
        User owner = createUser("owner");
        User attacker = createUser("attacker");

        byte[] pdf = createPdf(
                "Secure Vendor",
                "Invoice No: SEC-777",
                "Invoice Date: 10-12-2026",
                "Total: Rs. 500.00"
        );
        MockMultipartFile file = new MockMultipartFile("file", "sec.pdf", "application/pdf", pdf);
        ReceiptDto saved = receiptService.uploadAndProcessReceipt(file, owner.getId(), "WEB");

        // Cross-user isolation
        assertThrows(UnauthorizedException.class, () -> receiptService.getReceiptById(saved.getId(), attacker.getId()));
        UpdateReceiptRequest tamper = new UpdateReceiptRequest();
        tamper.setTotalAmount(new BigDecimal("1.00"));
        assertThrows(UnauthorizedException.class, () -> receiptService.updateReceipt(saved.getId(), attacker.getId(), tamper));
        assertThrows(UnauthorizedException.class, () -> receiptService.deleteReceipt(saved.getId(), attacker.getId()));

        // Invalid financial updates
        UpdateReceiptRequest negTotal = new UpdateReceiptRequest();
        negTotal.setTotalAmount(new BigDecimal("-50.00"));
        assertThrows(BadRequestException.class, () -> receiptService.updateReceipt(saved.getId(), owner.getId(), negTotal));

        UpdateReceiptRequest zeroTotal = new UpdateReceiptRequest();
        zeroTotal.setTotalAmount(BigDecimal.ZERO);
        assertThrows(BadRequestException.class, () -> receiptService.updateReceipt(saved.getId(), owner.getId(), zeroTotal));

        UpdateReceiptRequest taxExceedsTotal = new UpdateReceiptRequest();
        taxExceedsTotal.setTaxAmount(new BigDecimal("600.00"));
        assertThrows(BadRequestException.class, () -> receiptService.updateReceipt(saved.getId(), owner.getId(), taxExceedsTotal));

        UpdateReceiptRequest blankVendor = new UpdateReceiptRequest();
        blankVendor.setVendorName("   ");
        assertThrows(BadRequestException.class, () -> receiptService.updateReceipt(saved.getId(), owner.getId(), blankVendor));

        // Duplicate receipt in same month rejected
        MockMultipartFile dupFile = new MockMultipartFile("file", "sec_dup.pdf", "application/pdf", pdf);
        assertThrows(BadRequestException.class, () -> receiptService.uploadAndProcessReceipt(dupFile, owner.getId(), "WEB"));
    }

    @Test
    @DisplayName("isBusiness serializes explicitly as 'isBusiness' in JSON and toggles cleanly between Business and Personal")
    void testIsBusinessSerializationAndToggle() throws Exception {
        User owner = createUser("biztoggle");
        byte[] pdf = createPdf(
                "FreshMart Retail Pvt. Ltd.",
                "Invoice No: FM-2026-0789",
                "Invoice Date: 24-12-2026",
                "Subtotal: Rs. 310.00",
                "CGST (2.5%): Rs. 7.75",
                "SGST (2.5%): Rs. 7.75",
                "Total: Rs. 325.50"
        );
        MockMultipartFile file = new MockMultipartFile("file", "freshmart.pdf", "application/pdf", pdf);
        ReceiptDto saved = receiptService.uploadAndProcessReceipt(file, owner.getId(), "WEB");
        assertTrue(saved.isBusiness());

        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String jsonTrue = mapper.writeValueAsString(saved);
        assertTrue(jsonTrue.contains("\"isBusiness\":true"), "JSON must emit explicit 'isBusiness' key");

        UpdateReceiptRequest toPersonal = mapper.readValue("{\"isBusiness\":false}", UpdateReceiptRequest.class);
        assertEquals(Boolean.FALSE, toPersonal.getIsBusiness());
        ReceiptDto personal = receiptService.updateReceipt(saved.getId(), owner.getId(), toPersonal);
        assertFalse(personal.isBusiness());

        String jsonFalse = mapper.writeValueAsString(personal);
        assertTrue(jsonFalse.contains("\"isBusiness\":false"), "JSON must emit '\"isBusiness\":false'");

        UpdateReceiptRequest backToBusiness = mapper.readValue("{\"isBusiness\":true}", UpdateReceiptRequest.class);
        ReceiptDto business = receiptService.updateReceipt(saved.getId(), owner.getId(), backToBusiness);
        assertTrue(business.isBusiness());
    }
}
