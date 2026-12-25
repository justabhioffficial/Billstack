package com.billstack.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public class OcrResultDto {

    private String rawText;
    private String vendorName;
    private LocalDate receiptDate;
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
    private String currency = "INR";
    private String receiptNumber;
    private String paymentMode;
    private String ocrEngine;
    private BigDecimal ocrEngineConfidence;
    private BigDecimal overallConfidence;
    private Map<String, BigDecimal> fieldConfidences;
    private Map<String, String> fieldEvidence;
    private Map<String, String> fieldParsingStatus;

    public OcrResultDto() {}

    public String getRawText() { return rawText; }
    public void setRawText(String rawText) { this.rawText = rawText; }

    public String getVendorName() { return vendorName; }
    public void setVendorName(String vendorName) { this.vendorName = vendorName; }

    public LocalDate getReceiptDate() { return receiptDate; }
    public void setReceiptDate(LocalDate receiptDate) { this.receiptDate = receiptDate; }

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

    public String getOcrEngine() { return ocrEngine; }
    public void setOcrEngine(String ocrEngine) { this.ocrEngine = ocrEngine; }

    public BigDecimal getOcrEngineConfidence() { return ocrEngineConfidence; }
    public void setOcrEngineConfidence(BigDecimal ocrEngineConfidence) { this.ocrEngineConfidence = ocrEngineConfidence; }

    public BigDecimal getOverallConfidence() { return overallConfidence; }
    public void setOverallConfidence(BigDecimal overallConfidence) { this.overallConfidence = overallConfidence; }

    public Map<String, BigDecimal> getFieldConfidences() { return fieldConfidences; }
    public void setFieldConfidences(Map<String, BigDecimal> fieldConfidences) { this.fieldConfidences = fieldConfidences; }

    public Map<String, String> getFieldEvidence() { return fieldEvidence; }
    public void setFieldEvidence(Map<String, String> fieldEvidence) { this.fieldEvidence = fieldEvidence; }

    public Map<String, String> getFieldParsingStatus() { return fieldParsingStatus; }
    public void setFieldParsingStatus(Map<String, String> fieldParsingStatus) { this.fieldParsingStatus = fieldParsingStatus; }
}
