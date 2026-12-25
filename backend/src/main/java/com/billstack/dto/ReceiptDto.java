package com.billstack.dto;

import com.billstack.entity.Receipt;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;

public class ReceiptDto {
    private String id;
    private String userId;
    private String vendorName;
    private String receiptDate;
    private BigDecimal totalAmount;
    private BigDecimal subtotalAmount;
    private BigDecimal taxableAmount;
    private BigDecimal taxAmount;
    private BigDecimal cgstAmount;
    private BigDecimal sgstAmount;
    private BigDecimal igstAmount;
    private BigDecimal discountAmount;
    private BigDecimal additionalCharges;
    private Boolean taxInclusive;
    private String currency;
    private String receiptNumber;
    private String paymentMode;
    private String categoryId;
    private String categoryName;
    private String categoryColor;
    @JsonProperty("isBusiness")
    @JsonAlias("business")
    private boolean isBusiness;
    private String fileKey;
    private String originalFilename;
    private String mimeType;
    private long fileSize;
    private String source;
    private String ocrStatus;
    private String ocrRawText;
    private String ocrEngine;
    private BigDecimal ocrEngineConfidence;
    private BigDecimal overallConfidence;
    private String validationStatus;
    private String validationSummary;
    private List<String> validationIssues;
    private String verifiedBy;
    private String verifiedAt;
    private List<ReceiptFieldDto> fields;
    private String fileUrl;
    private String createdAt;

    public ReceiptDto() {}

    public static ReceiptDto fromEntity(Receipt receipt, String categoryName, String categoryColor, String fileUrl) {
        ReceiptDto dto = new ReceiptDto();
        dto.setId(receipt.getId());
        dto.setUserId(receipt.getUserId());
        dto.setVendorName(receipt.getVendorName());
        dto.setReceiptDate(receipt.getReceiptDate() != null ? receipt.getReceiptDate().toString() : null);
        dto.setTotalAmount(receipt.getTotalAmount());
        dto.setSubtotalAmount(receipt.getSubtotalAmount());
        dto.setTaxableAmount(receipt.getTaxableAmount());
        dto.setTaxAmount(receipt.getTaxAmount());
        dto.setCgstAmount(receipt.getCgstAmount());
        dto.setSgstAmount(receipt.getSgstAmount());
        dto.setIgstAmount(receipt.getIgstAmount());
        dto.setDiscountAmount(receipt.getDiscountAmount());
        dto.setAdditionalCharges(receipt.getAdditionalCharges());
        dto.setTaxInclusive(receipt.getTaxInclusive());
        dto.setCurrency(receipt.getCurrency());
        dto.setReceiptNumber(receipt.getReceiptNumber());
        dto.setPaymentMode(receipt.getPaymentMode());
        dto.setCategoryId(receipt.getCategoryId());
        dto.setCategoryName(categoryName);
        dto.setCategoryColor(categoryColor);
        dto.setBusiness(receipt.isBusiness());
        dto.setFileKey(receipt.getFileKey());
        dto.setOriginalFilename(receipt.getOriginalFilename());
        dto.setMimeType(receipt.getMimeType());
        dto.setFileSize(receipt.getFileSize());
        dto.setSource(receipt.getSource());
        dto.setOcrStatus(receipt.getOcrStatus());
        dto.setOcrRawText(receipt.getOcrRawText());
        dto.setOcrEngine(receipt.getOcrEngine());
        dto.setOcrEngineConfidence(receipt.getOcrEngineConfidence());
        dto.setOverallConfidence(receipt.getOverallConfidence());
        dto.setValidationStatus(receipt.getValidationStatus());
        dto.setValidationSummary(receipt.getValidationSummary());
        if (receipt.getValidationSummary() != null && !receipt.getValidationSummary().isBlank()) {
            dto.setValidationIssues(List.of(receipt.getValidationSummary().split("\\s*\\|\\s*")));
        } else {
            dto.setValidationIssues(List.of());
        }
        dto.setVerifiedBy(receipt.getVerifiedBy());
        dto.setVerifiedAt(receipt.getVerifiedAt() != null ? receipt.getVerifiedAt().toString() : null);
        dto.setFileUrl(fileUrl);
        dto.setCreatedAt(receipt.getCreatedAt() != null ? receipt.getCreatedAt().toString() : null);
        return dto;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getVendorName() { return vendorName; }
    public void setVendorName(String vendorName) { this.vendorName = vendorName; }

    public String getReceiptDate() { return receiptDate; }
    public void setReceiptDate(String receiptDate) { this.receiptDate = receiptDate; }

    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

    public BigDecimal getSubtotalAmount() { return subtotalAmount; }
    public void setSubtotalAmount(BigDecimal subtotalAmount) { this.subtotalAmount = subtotalAmount; }

    public BigDecimal getTaxableAmount() { return taxableAmount; }
    public void setTaxableAmount(BigDecimal taxableAmount) { this.taxableAmount = taxableAmount; }

    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }

    public BigDecimal getCgstAmount() { return cgstAmount; }
    public void setCgstAmount(BigDecimal cgstAmount) { this.cgstAmount = cgstAmount; }

    public BigDecimal getSgstAmount() { return sgstAmount; }
    public void setSgstAmount(BigDecimal sgstAmount) { this.sgstAmount = sgstAmount; }

    public BigDecimal getIgstAmount() { return igstAmount; }
    public void setIgstAmount(BigDecimal igstAmount) { this.igstAmount = igstAmount; }

    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }

    public BigDecimal getAdditionalCharges() { return additionalCharges; }
    public void setAdditionalCharges(BigDecimal additionalCharges) { this.additionalCharges = additionalCharges; }

    public Boolean getTaxInclusive() { return taxInclusive; }
    public void setTaxInclusive(Boolean taxInclusive) { this.taxInclusive = taxInclusive; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public String getReceiptNumber() { return receiptNumber; }
    public void setReceiptNumber(String receiptNumber) { this.receiptNumber = receiptNumber; }

    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String paymentMode) { this.paymentMode = paymentMode; }

    public String getCategoryId() { return categoryId; }
    public void setCategoryId(String categoryId) { this.categoryId = categoryId; }

    public String getCategoryName() { return categoryName; }
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }

    public String getCategoryColor() { return categoryColor; }
    public void setCategoryColor(String categoryColor) { this.categoryColor = categoryColor; }

    @JsonProperty("isBusiness")
    public boolean isBusiness() { return isBusiness; }
    @JsonProperty("isBusiness")
    @JsonAlias("business")
    public void setBusiness(boolean isBusiness) { this.isBusiness = isBusiness; }

    public String getFileKey() { return fileKey; }
    public void setFileKey(String fileKey) { this.fileKey = fileKey; }

    public String getOriginalFilename() { return originalFilename; }
    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public long getFileSize() { return fileSize; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getOcrStatus() { return ocrStatus; }
    public void setOcrStatus(String ocrStatus) { this.ocrStatus = ocrStatus; }

    public String getOcrRawText() { return ocrRawText; }
    public void setOcrRawText(String ocrRawText) { this.ocrRawText = ocrRawText; }

    public String getOcrEngine() { return ocrEngine; }
    public void setOcrEngine(String ocrEngine) { this.ocrEngine = ocrEngine; }

    public BigDecimal getOcrEngineConfidence() { return ocrEngineConfidence; }
    public void setOcrEngineConfidence(BigDecimal ocrEngineConfidence) { this.ocrEngineConfidence = ocrEngineConfidence; }

    public BigDecimal getOverallConfidence() { return overallConfidence; }
    public void setOverallConfidence(BigDecimal overallConfidence) { this.overallConfidence = overallConfidence; }

    public String getValidationStatus() { return validationStatus; }
    public void setValidationStatus(String validationStatus) { this.validationStatus = validationStatus; }

    public String getValidationSummary() { return validationSummary; }
    public void setValidationSummary(String validationSummary) { this.validationSummary = validationSummary; }

    public List<String> getValidationIssues() { return validationIssues; }
    public void setValidationIssues(List<String> validationIssues) { this.validationIssues = validationIssues; }

    public String getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(String verifiedBy) { this.verifiedBy = verifiedBy; }

    public String getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(String verifiedAt) { this.verifiedAt = verifiedAt; }

    public List<ReceiptFieldDto> getFields() { return fields; }
    public void setFields(List<ReceiptFieldDto> fields) { this.fields = fields; }

    public String getFileUrl() { return fileUrl; }
    public void setFileUrl(String fileUrl) { this.fileUrl = fileUrl; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
