package com.billstack.dto;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FinancialValidationResult {

    public static final String STATUS_VALID = "VALID";
    public static final String STATUS_WARNING = "WARNING";
    public static final String STATUS_INVALID = "INVALID";

    private String status = STATUS_VALID;
    private String recommendedOcrStatus = "COMPLETED";
    private List<String> issues = new ArrayList<>();
    private Map<String, String> fieldStatuses = new LinkedHashMap<>();

    public void addIssue(String field, String severity, String message) {
        issues.add(message);
        if (field != null) {
            String current = fieldStatuses.get(field);
            if (current == null || STATUS_INVALID.equals(severity)
                    || (STATUS_WARNING.equals(severity) && STATUS_VALID.equals(current))) {
                fieldStatuses.put(field, severity);
            }
        }
        if (STATUS_INVALID.equals(severity)) {
            status = STATUS_INVALID;
            recommendedOcrStatus = "NEEDS_REVIEW";
        } else if (STATUS_WARNING.equals(severity) && STATUS_VALID.equals(status)) {
            status = STATUS_WARNING;
            recommendedOcrStatus = "NEEDS_REVIEW";
        }
    }

    public void markFieldValid(String field) {
        fieldStatuses.putIfAbsent(field, STATUS_VALID);
    }

    public String getSummary() {
        return issues.isEmpty() ? null : String.join(" | ", issues);
    }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getRecommendedOcrStatus() { return recommendedOcrStatus; }
    public void setRecommendedOcrStatus(String recommendedOcrStatus) { this.recommendedOcrStatus = recommendedOcrStatus; }

    public List<String> getIssues() { return issues; }
    public void setIssues(List<String> issues) { this.issues = issues; }

    public Map<String, String> getFieldStatuses() { return fieldStatuses; }
    public void setFieldStatuses(Map<String, String> fieldStatuses) { this.fieldStatuses = fieldStatuses; }
}
