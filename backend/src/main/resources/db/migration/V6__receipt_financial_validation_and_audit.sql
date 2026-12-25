-- Dhanvarya V6: Receipt Financial Validation, Structured Tax Breakdown, OCR Provenance & Audit Trail
-- Compatible with MySQL 8 / TiDB Cloud and H2 MySQL mode. All columns nullable/defaulted for zero downtime.

ALTER TABLE receipts ADD COLUMN subtotal_amount DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN taxable_amount DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN cgst_amount DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN sgst_amount DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN igst_amount DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN discount_amount DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN additional_charges DECIMAL(12, 2) NULL;
ALTER TABLE receipts ADD COLUMN tax_inclusive BOOLEAN NULL;
ALTER TABLE receipts ADD COLUMN validation_status VARCHAR(20) NULL;
ALTER TABLE receipts ADD COLUMN validation_summary TEXT NULL;
ALTER TABLE receipts ADD COLUMN ocr_engine VARCHAR(30) NULL;
ALTER TABLE receipts ADD COLUMN ocr_engine_confidence DECIMAL(5, 2) NULL;
ALTER TABLE receipts ADD COLUMN verified_by VARCHAR(36) NULL;
ALTER TABLE receipts ADD COLUMN verified_at DATETIME NULL;

ALTER TABLE receipt_fields ADD COLUMN original_value VARCHAR(512) NULL;
ALTER TABLE receipt_fields ADD COLUMN evidence_text VARCHAR(512) NULL;
ALTER TABLE receipt_fields ADD COLUMN parsing_status VARCHAR(30) NULL;
ALTER TABLE receipt_fields ADD COLUMN validation_status VARCHAR(30) NULL;
ALTER TABLE receipt_fields ADD COLUMN confidence_source VARCHAR(30) NULL;
ALTER TABLE receipt_fields ADD COLUMN manually_corrected BOOLEAN NOT NULL DEFAULT FALSE;
