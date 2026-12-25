package com.billstack.service;

import com.billstack.common.PagedResponse;
import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.ResourceNotFoundException;
import com.billstack.common.exception.UnauthorizedException;
import com.billstack.dto.FinancialValidationResult;
import com.billstack.dto.OcrResultDto;
import com.billstack.dto.ReceiptDto;
import com.billstack.dto.ReceiptFieldDto;
import com.billstack.dto.UpdateReceiptRequest;
import com.billstack.entity.Category;
import com.billstack.entity.Receipt;
import com.billstack.entity.ReceiptField;
import com.billstack.ocr.OCRService;
import com.billstack.repository.CategoryRepository;
import com.billstack.repository.ReceiptFieldRepository;
import com.billstack.repository.ReceiptRepository;
import com.billstack.storage.StorageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class ReceiptService {

    private final ReceiptRepository receiptRepository;
    private final ReceiptFieldRepository receiptFieldRepository;
    private final CategoryRepository categoryRepository;
    private final StorageService storageService;
    private final OCRService ocrService;
    private final CategorizationService categorizationService;
    private final UsageLimitService usageLimitService;
    private final ReferralService referralService;
    private final FinancialValidationService financialValidationService;
    private final AuditService auditService;
    private final TransactionTemplate txTemplate;

    private static final Set<String> ALLOWED_MIME_TYPES = new HashSet<>(Arrays.asList(
            "image/jpeg", "image/png", "image/jpg", "application/pdf"
    ));

    private static final Set<String> TRACKED_FIELDS = Set.of(
            "vendor", "date", "total", "subtotal", "tax", "cgst", "sgst", "igst",
            "discount", "additionalCharges", "invoiceNo", "paymentMode", "currency"
    );

    public ReceiptService(
            ReceiptRepository receiptRepository,
            ReceiptFieldRepository receiptFieldRepository,
            CategoryRepository categoryRepository,
            StorageService storageService,
            OCRService ocrService,
            CategorizationService categorizationService,
            UsageLimitService usageLimitService,
            ReferralService referralService,
            FinancialValidationService financialValidationService,
            AuditService auditService,
            PlatformTransactionManager transactionManager
    ) {
        this.receiptRepository = receiptRepository;
        this.receiptFieldRepository = receiptFieldRepository;
        this.categoryRepository = categoryRepository;
        this.storageService = storageService;
        this.ocrService = ocrService;
        this.categorizationService = categorizationService;
        this.usageLimitService = usageLimitService;
        this.referralService = referralService;
        this.financialValidationService = financialValidationService;
        this.auditService = auditService;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    public ReceiptDto uploadAndProcessReceipt(MultipartFile file, String userId, String source) {
        if (file.isEmpty()) {
            throw new BadRequestException("Please select a valid receipt image or PDF file.");
        }

        String mimeType = file.getContentType();
        if (mimeType == null || !ALLOWED_MIME_TYPES.contains(mimeType.toLowerCase())) {
            throw new BadRequestException("Invalid file type. Only JPG, PNG, and PDF files are supported.");
        }

        if (file.getSize() > 10 * 1024 * 1024) {
            throw new BadRequestException("File size exceeds maximum limit of 10MB.");
        }

        validateMagicBytes(file);

        // Check & increment monthly usage in its own short REQUIRES_NEW transaction
        usageLimitService.checkAndIncrementUsage(userId);

        final String fileKey;
        try {
            fileKey = storageService.store(file, userId);
        } catch (RuntimeException ex) {
            usageLimitService.decrementUsage(userId);
            throw ex;
        }

        final String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "receipt";
        final String finalMimeType = mimeType;
        final long fileSize = file.getSize();
        final String finalSource = source != null ? source : "WEB";

        Receipt initialReceipt = txTemplate.execute(status -> {
            Receipt r = new Receipt();
            r.setUserId(userId);
            r.setFileKey(fileKey);
            r.setOriginalFilename(originalFilename);
            r.setMimeType(finalMimeType);
            r.setFileSize(fileSize);
            r.setSource(finalSource);
            r.setOcrStatus("PROCESSING");
            r.setBusiness(true);
            return receiptRepository.save(r);
        });

        // Run OCR COMPLETELY OUTSIDE any database transaction or row lock
        OcrResultDto ocrResult = null;
        Exception ocrException = null;
        try (InputStream stream = storageService.loadAsResource(fileKey)) {
            ocrResult = ocrService.processReceipt(stream, originalFilename);
        } catch (Exception ex) {
            ocrException = ex;
        }

        final OcrResultDto finalOcr = ocrResult;
        final Exception finalOcrEx = ocrException;
        Receipt savedReceipt;
        try {
            savedReceipt = txTemplate.execute(status -> {
                Receipt r = receiptRepository.findById(initialReceipt.getId())
                        .orElse(initialReceipt);

                if (finalOcrEx != null || finalOcr == null) {
                    r.setOcrStatus("FAILED");
                    r.setValidationStatus(FinancialValidationResult.STATUS_INVALID);
                    r.setValidationSummary("OCR processing failed. Please enter receipt details manually.");
                    return receiptRepository.save(r);
                }

                // Populate extracted fields (never fabricate missing optional fields!)
                r.setVendorName(finalOcr.getVendorName());
                r.setReceiptDate(finalOcr.getReceiptDate());
                r.setTotalAmount(finalOcr.getTotalAmount());
                r.setSubtotalAmount(finalOcr.getSubtotalAmount());
                r.setTaxableAmount(finalOcr.getTaxableAmount());
                r.setTaxAmount(finalOcr.getTaxAmount());
                r.setCgstAmount(finalOcr.getCgstAmount());
                r.setSgstAmount(finalOcr.getSgstAmount());
                r.setIgstAmount(finalOcr.getIgstAmount());
                r.setDiscountAmount(finalOcr.getDiscountAmount());
                r.setAdditionalCharges(finalOcr.getAdditionalCharges());
                r.setTaxInclusive(finalOcr.getTaxInclusive());
                r.setCurrency(finalOcr.getCurrency() != null ? finalOcr.getCurrency() : "INR");
                r.setReceiptNumber(finalOcr.getReceiptNumber());
                r.setPaymentMode(finalOcr.getPaymentMode());
                r.setOcrRawText(finalOcr.getRawText());
                r.setOcrEngine(finalOcr.getOcrEngine());
                r.setOcrEngineConfidence(finalOcr.getOcrEngineConfidence());
                r.setOverallConfidence(finalOcr.getOverallConfidence());

                String categoryId = categorizationService.categorizeVendor(userId, finalOcr.getVendorName());
                r.setCategoryId(categoryId);

                // Deterministic field-specific & financial validation (replaces broken generic < 80% threshold!)
                FinancialValidationResult validation = financialValidationService.validateOcrResult(finalOcr);
                r.setValidationStatus(validation.getStatus());
                r.setValidationSummary(validation.getSummary());
                r.setOcrStatus(validation.getRecommendedOcrStatus());

                // Persist auditable field-level metadata with original OCR value preserved forever
                Map<String, BigDecimal> confs = finalOcr.getFieldConfidences() != null
                        ? finalOcr.getFieldConfidences() : Collections.emptyMap();
                Map<String, String> evidenceMap = finalOcr.getFieldEvidence() != null
                        ? finalOcr.getFieldEvidence() : Collections.emptyMap();
                Map<String, String> parsingMap = finalOcr.getFieldParsingStatus() != null
                        ? finalOcr.getFieldParsingStatus() : Collections.emptyMap();

                for (String fieldName : TRACKED_FIELDS) {
                    String val = getFieldVal(r, fieldName);
                    BigDecimal conf = confs.get(fieldName);
                    String ev = evidenceMap.get(fieldName);
                    String pStatus = parsingMap.getOrDefault(fieldName, val != null ? "EXTRACTED" : "NOT_PRESENT");
                    String vStatus = validation.getFieldStatuses().getOrDefault(
                            fieldName,
                            val != null ? FinancialValidationResult.STATUS_VALID : "MISSING_OPTIONAL"
                    );

                    // Save metadata for all extracted values, required fields, or fields flagged by validation
                    boolean isRequired = "vendor".equals(fieldName) || "date".equals(fieldName) || "total".equals(fieldName);
                    if (val != null || isRequired || conf != null || FinancialValidationResult.STATUS_INVALID.equals(vStatus)
                            || FinancialValidationResult.STATUS_WARNING.equals(vStatus)) {
                        ReceiptField field = new ReceiptField(r.getId(), fieldName, val, conf);
                        field.setOriginalValue(val);
                        field.setEvidenceText(ev);
                        field.setParsingStatus(pStatus);
                        field.setValidationStatus(vStatus);
                        field.setConfidenceSource(
                                conf != null && conf.compareTo(BigDecimal.ZERO) > 0
                                        ? (finalOcr.getOcrEngine() != null ? finalOcr.getOcrEngine() + "_PARSER" : "PARSER")
                                        : "NONE"
                        );
                        field.setManuallyCorrected(false);
                        receiptFieldRepository.save(field);
                    }
                }

                checkForDuplicateReceipt(userId, r.getId(), r.getReceiptNumber(), r.getVendorName(), r.getTotalAmount(), r.getReceiptDate());
                return receiptRepository.save(r);
            });
        } catch (BadRequestException ex) {
            storageService.delete(fileKey);
            txTemplate.executeWithoutResult(status -> receiptRepository.deleteById(initialReceipt.getId()));
            usageLimitService.decrementUsage(userId);
            throw ex;
        }

        try {
            referralService.activateReferralIfEligible(userId);
        } catch (Exception ignored) {}

        auditService.logAction(
                userId,
                "RECEIPT_UPLOADED",
                savedReceipt.getId(),
                null,
                null,
                "SUCCESS",
                "engine=" + savedReceipt.getOcrEngine()
                        + ", validationStatus=" + savedReceipt.getValidationStatus()
                        + ", ocrStatus=" + savedReceipt.getOcrStatus()
        );

        return mapToDto(savedReceipt, true);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReceiptDto> getReceipts(
            String userId,
            String categoryId,
            Boolean isBusiness,
            String status,
            LocalDate startDate,
            LocalDate endDate,
            String search,
            int page,
            int size
    ) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("receiptDate").descending().and(Sort.by("createdAt").descending()));
        Page<Receipt> pageResult = receiptRepository.findWithFilters(userId, categoryId, isBusiness, status, startDate, endDate, search, pageable);

        List<ReceiptDto> dtos = pageResult.getContent().stream().map(r -> mapToDto(r, false)).toList();

        return new PagedResponse<>(
                dtos,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages(),
                pageResult.isLast()
        );
    }

    @Transactional(readOnly = true)
    public ReceiptDto getReceiptById(String id, String userId) {
        Receipt receipt = receiptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Receipt not found with id: " + id));

        if (!receipt.getUserId().equals(userId)) {
            throw new UnauthorizedException("You do not have permission to access this receipt.");
        }

        return mapToDto(receipt, true);
    }

    @Transactional
    public ReceiptDto updateReceipt(String id, String userId, UpdateReceiptRequest request) {
        Receipt receipt = receiptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Receipt not found with id: " + id));

        if (!receipt.getUserId().equals(userId)) {
            throw new UnauthorizedException("You do not have permission to modify this receipt.");
        }

        // Strict backend financial input validation (never trust frontend amounts!)
        validateUpdateRequest(request);

        Map<String, String> beforeValues = new LinkedHashMap<>();
        for (String f : TRACKED_FIELDS) {
            beforeValues.put(f, getFieldVal(receipt, f));
        }

        if (request.getVendorName() != null) receipt.setVendorName(request.getVendorName().trim());
        if (request.getReceiptDate() != null) receipt.setReceiptDate(request.getReceiptDate());
        if (request.getTotalAmount() != null) receipt.setTotalAmount(request.getTotalAmount());
        if (request.getSubtotalAmount() != null) receipt.setSubtotalAmount(request.getSubtotalAmount());
        if (request.getTaxAmount() != null) receipt.setTaxAmount(request.getTaxAmount());
        if (request.getCgstAmount() != null) receipt.setCgstAmount(request.getCgstAmount());
        if (request.getSgstAmount() != null) receipt.setSgstAmount(request.getSgstAmount());
        if (request.getIgstAmount() != null) receipt.setIgstAmount(request.getIgstAmount());
        if (request.getDiscountAmount() != null) receipt.setDiscountAmount(request.getDiscountAmount());
        if (request.getAdditionalCharges() != null) receipt.setAdditionalCharges(request.getAdditionalCharges());
        if (request.getTaxInclusive() != null) receipt.setTaxInclusive(request.getTaxInclusive());
        if (request.getCurrency() != null && !request.getCurrency().isBlank()) {
            receipt.setCurrency(request.getCurrency().trim().toUpperCase());
        }
        if (request.getReceiptNumber() != null) {
            String trimmedInv = request.getReceiptNumber().trim();
            receipt.setReceiptNumber(trimmedInv.isEmpty() ? null : trimmedInv);
        }
        if (request.getPaymentMode() != null) {
            String trimmedMode = request.getPaymentMode().trim();
            receipt.setPaymentMode(trimmedMode.isEmpty() ? null : trimmedMode);
        }
        if (request.getCategoryId() != null) receipt.setCategoryId(request.getCategoryId());
        if (request.getIsBusiness() != null) receipt.setBusiness(request.getIsBusiness());

        // Cross-check final tax vs total on the backend
        if (receipt.getTaxAmount() != null && receipt.getTotalAmount() != null
                && receipt.getTotalAmount().compareTo(BigDecimal.ZERO) > 0
                && receipt.getTaxAmount().compareTo(receipt.getTotalAmount()) >= 0) {
            throw new BadRequestException("Tax / GST amount cannot equal or exceed the total payable amount.");
        }

        // Check duplicate receipt in this month before persisting
        checkForDuplicateReceipt(userId, receipt.getId(), receipt.getReceiptNumber(),
                receipt.getVendorName(), receipt.getTotalAmount(), receipt.getReceiptDate());

        // Re-run deterministic financial validation on the corrected record (no blind COMPLETED!)
        FinancialValidationResult validation = financialValidationService.validateReceipt(receipt, false);
        receipt.setValidationStatus(validation.getStatus());
        receipt.setValidationSummary(validation.getSummary());
        if (FinancialValidationResult.STATUS_INVALID.equals(validation.getStatus())) {
            receipt.setOcrStatus("NEEDS_REVIEW");
        } else {
            receipt.setOcrStatus("COMPLETED");
            receipt.setVerifiedBy(userId);
            receipt.setVerifiedAt(LocalDateTime.now());
        }

        receipt = receiptRepository.save(receipt);

        // Preserve original OCR values in receipt_fields and record manual correction audit diff
        List<ReceiptField> existingFields = receiptFieldRepository.findByReceiptId(receipt.getId());
        Map<String, ReceiptField> fieldMap = new HashMap<>();
        for (ReceiptField rf : existingFields) {
            fieldMap.put(rf.getFieldName(), rf);
        }

        List<String> diffs = new ArrayList<>();
        for (String f : TRACKED_FIELDS) {
            String oldVal = beforeValues.get(f);
            String newVal = getFieldVal(receipt, f);
            boolean changed = !Objects.equals(oldVal, newVal);

            ReceiptField rf = fieldMap.get(f);
            if (changed) {
                diffs.add(f + ": '" + oldVal + "' -> '" + newVal + "'");
                if (rf == null) {
                    rf = new ReceiptField(receipt.getId(), f, newVal, null);
                    rf.setOriginalValue(oldVal);
                    rf.setConfidenceSource("MANUAL");
                }
                // NEVER overwrite rf.originalValue!
                rf.setFieldValue(newVal);
                rf.setManuallyCorrected(true);
                rf.setParsingStatus("MANUAL_EDIT");
                rf.setValidationStatus(validation.getFieldStatuses().getOrDefault(f, FinancialValidationResult.STATUS_VALID));
                receiptFieldRepository.save(rf);
            } else if (rf != null) {
                String newVStatus = validation.getFieldStatuses().get(f);
                if (newVStatus != null && !newVStatus.equals(rf.getValidationStatus())) {
                    rf.setValidationStatus(newVStatus);
                    receiptFieldRepository.save(rf);
                }
            }
        }

        if (!diffs.isEmpty()) {
            auditService.logAction(
                    userId,
                    "RECEIPT_MANUAL_CORRECTION",
                    receipt.getId(),
                    null,
                    null,
                    "SUCCESS",
                    String.join("; ", diffs)
            );
        }

        return mapToDto(receipt, true);
    }

    private void validateUpdateRequest(UpdateReceiptRequest request) {
        if (request.getVendorName() != null && request.getVendorName().trim().isEmpty()) {
            throw new BadRequestException("Vendor name cannot be blank.");
        }
        if (request.getTotalAmount() != null) {
            if (request.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("Total payable amount must be greater than zero.");
            }
            if (request.getTotalAmount().compareTo(FinancialValidationService.MAX_REASONABLE_AMOUNT) > 0) {
                throw new BadRequestException("Total amount exceeds the maximum allowed limit.");
            }
        }
        if (request.getTaxAmount() != null && request.getTaxAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Tax / GST amount cannot be negative.");
        }
        if (request.getSubtotalAmount() != null && request.getSubtotalAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Subtotal amount cannot be negative.");
        }
        if (request.getCgstAmount() != null && request.getCgstAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("CGST amount cannot be negative.");
        }
        if (request.getSgstAmount() != null && request.getSgstAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("SGST amount cannot be negative.");
        }
        if (request.getIgstAmount() != null && request.getIgstAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("IGST amount cannot be negative.");
        }
        if (request.getDiscountAmount() != null && request.getDiscountAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Discount amount cannot be negative.");
        }
        if (request.getAdditionalCharges() != null && request.getAdditionalCharges().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Additional charges cannot be negative.");
        }
        if (request.getReceiptDate() != null && request.getReceiptDate().getYear() < 2000) {
            throw new BadRequestException("Receipt date must be in year 2000 or later.");
        }
    }

    public void checkForDuplicateReceipt(String userId, String excludeId, String receiptNumber, String vendorName, BigDecimal totalAmount, LocalDate receiptDate) {
        LocalDate date = (receiptDate != null) ? receiptDate : LocalDate.now();
        LocalDate startDate = date.withDayOfMonth(1);
        LocalDate endDate = date.withDayOfMonth(date.lengthOfMonth());

        List<Receipt> duplicates = receiptRepository.findDuplicateInMonth(
                userId, excludeId, startDate, endDate, receiptNumber, vendorName, totalAmount
        );

        if (!duplicates.isEmpty()) {
            Receipt dup = duplicates.get(0);
            String dupNum = (dup.getReceiptNumber() != null && !dup.getReceiptNumber().isBlank())
                    ? dup.getReceiptNumber()
                    : (receiptNumber != null ? receiptNumber : "N/A");
            String vendor = (dup.getVendorName() != null && !dup.getVendorName().isBlank())
                    ? dup.getVendorName()
                    : (vendorName != null ? vendorName : "Unknown Vendor");
            throw new BadRequestException("Receipt already uploaded: A bill with invoice/receipt number '" + dupNum + "' (Vendor: " + vendor + ") was already attached in this month.");
        }
    }

    @Transactional
    public void deleteReceipt(String id, String userId) {
        Receipt receipt = receiptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Receipt not found with id: " + id));

        if (!receipt.getUserId().equals(userId)) {
            throw new UnauthorizedException("You do not have permission to delete this receipt.");
        }

        storageService.delete(receipt.getFileKey());
        receiptFieldRepository.deleteByReceiptId(id);
        receiptRepository.delete(receipt);

        auditService.logAction(userId, "RECEIPT_DELETED", id, null, null, "SUCCESS",
                "vendor=" + receipt.getVendorName() + ", total=" + receipt.getTotalAmount());
    }

    private ReceiptDto mapToDto(Receipt receipt, boolean includeFields) {
        String categoryName = "Other";
        String categoryColor = "#64748B";

        if (receipt.getCategoryId() != null) {
            Optional<Category> catOpt = categoryRepository.findById(receipt.getCategoryId());
            if (catOpt.isPresent()) {
                categoryName = catOpt.get().getName();
                categoryColor = catOpt.get().getColor();
            }
        }

        String fileUrl = storageService.getFileUrl(receipt.getFileKey());
        ReceiptDto dto = ReceiptDto.fromEntity(receipt, categoryName, categoryColor, fileUrl);
        if (includeFields) {
            List<ReceiptFieldDto> fields = receiptFieldRepository.findByReceiptId(receipt.getId())
                    .stream()
                    .map(ReceiptFieldDto::fromEntity)
                    .toList();
            dto.setFields(fields);
        }
        return dto;
    }

    private String getFieldVal(Receipt receipt, String fieldName) {
        return switch (fieldName) {
            case "vendor" -> receipt.getVendorName();
            case "date" -> receipt.getReceiptDate() != null ? receipt.getReceiptDate().toString() : null;
            case "total" -> receipt.getTotalAmount() != null ? receipt.getTotalAmount().toString() : null;
            case "subtotal" -> receipt.getSubtotalAmount() != null ? receipt.getSubtotalAmount().toString() : null;
            case "tax" -> receipt.getTaxAmount() != null ? receipt.getTaxAmount().toString() : null;
            case "cgst" -> receipt.getCgstAmount() != null ? receipt.getCgstAmount().toString() : null;
            case "sgst" -> receipt.getSgstAmount() != null ? receipt.getSgstAmount().toString() : null;
            case "igst" -> receipt.getIgstAmount() != null ? receipt.getIgstAmount().toString() : null;
            case "discount" -> receipt.getDiscountAmount() != null ? receipt.getDiscountAmount().toString() : null;
            case "additionalCharges" -> receipt.getAdditionalCharges() != null ? receipt.getAdditionalCharges().toString() : null;
            case "invoiceNo" -> receipt.getReceiptNumber();
            case "paymentMode" -> receipt.getPaymentMode();
            case "currency" -> receipt.getCurrency();
            default -> null;
        };
    }

    private void validateMagicBytes(MultipartFile file) {
        try (InputStream is = file.getInputStream()) {
            byte[] header = new byte[8];
            int read = is.read(header, 0, header.length);
            if (read < 4) {
                throw new BadRequestException("Uploaded file is empty or corrupted.");
            }
            boolean isPng = (header[0] & 0xFF) == 0x89 && (header[1] & 0xFF) == 0x50 &&
                            (header[2] & 0xFF) == 0x4E && (header[3] & 0xFF) == 0x47;
            boolean isJpg = (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 &&
                            (header[2] & 0xFF) == 0xFF;
            boolean isPdf = (header[0] & 0xFF) == 0x25 && (header[1] & 0xFF) == 0x50 &&
                            (header[2] & 0xFF) == 0x44 && (header[3] & 0xFF) == 0x46;

            if (!isPng && !isJpg && !isPdf) {
                throw new BadRequestException("Invalid file signature. File header magic bytes do not match JPG, PNG, or PDF format.");
            }
        } catch (IOException e) {
            throw new BadRequestException("Failed to read file signature for validation.");
        }
    }
}
