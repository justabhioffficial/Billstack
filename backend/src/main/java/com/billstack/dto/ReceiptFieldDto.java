package com.billstack.dto;

import com.billstack.entity.ReceiptField;
import java.math.BigDecimal;

public class ReceiptFieldDto {
    private String fieldName;
    private String fieldValue;
    private String originalValue;
    private BigDecimal confidence;
    private String confidenceSource;
    private String evidenceText;
    private String parsingStatus;
    private String validationStatus;
    private boolean manuallyCorrected;

    public ReceiptFieldDto() {}

    public static ReceiptFieldDto fromEntity(ReceiptField f) {
        ReceiptFieldDto dto = new ReceiptFieldDto();
        dto.setFieldName(f.getFieldName());
        dto.setFieldValue(f.getFieldValue());
        dto.setOriginalValue(f.getOriginalValue());
        dto.setConfidence(f.getConfidence());
        dto.setConfidenceSource(f.getConfidenceSource());
        dto.setEvidenceText(f.getEvidenceText());
        dto.setParsingStatus(f.getParsingStatus());
        dto.setValidationStatus(f.getValidationStatus());
        dto.setManuallyCorrected(f.isManuallyCorrected());
        return dto;
    }

    public String getFieldName() { return fieldName; }
    public void setFieldName(String fieldName) { this.fieldName = fieldName; }

    public String getFieldValue() { return fieldValue; }
    public void setFieldValue(String fieldValue) { this.fieldValue = fieldValue; }

    public String getOriginalValue() { return originalValue; }
    public void setOriginalValue(String originalValue) { this.originalValue = originalValue; }

    public BigDecimal getConfidence() { return confidence; }
    public void setConfidence(BigDecimal confidence) { this.confidence = confidence; }

    public String getConfidenceSource() { return confidenceSource; }
    public void setConfidenceSource(String confidenceSource) { this.confidenceSource = confidenceSource; }

    public String getEvidenceText() { return evidenceText; }
    public void setEvidenceText(String evidenceText) { this.evidenceText = evidenceText; }

    public String getParsingStatus() { return parsingStatus; }
    public void setParsingStatus(String parsingStatus) { this.parsingStatus = parsingStatus; }

    public String getValidationStatus() { return validationStatus; }
    public void setValidationStatus(String validationStatus) { this.validationStatus = validationStatus; }

    public boolean isManuallyCorrected() { return manuallyCorrected; }
    public void setManuallyCorrected(boolean manuallyCorrected) { this.manuallyCorrected = manuallyCorrected; }
}
