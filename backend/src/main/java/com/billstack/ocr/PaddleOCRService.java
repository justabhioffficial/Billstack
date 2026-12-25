package com.billstack.ocr;

import com.billstack.dto.OcrResultDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class PaddleOCRService implements OCRService {

    private static final Logger log = LoggerFactory.getLogger(PaddleOCRService.class);
    private static final long OCR_TIMEOUT_SECONDS = 45L;

    private final ReceiptTextParser parser;
    private final MockOCRService mockFallbackService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String ocrProvider;

    public PaddleOCRService(
            ReceiptTextParser parser,
            MockOCRService mockFallbackService,
            @Value("${billstack.ocr.provider:auto}") String ocrProvider
    ) {
        this.parser = parser;
        this.mockFallbackService = mockFallbackService;
        this.ocrProvider = ocrProvider != null ? ocrProvider.trim().toLowerCase() : "auto";
    }

    @Override
    public OcrResultDto processReceipt(InputStream imageStream, String originalFilename) {
        if ("mock".equals(ocrProvider)) {
            return mockFallbackService.processReceipt(imageStream, originalFilename);
        }

        File tempFile = null;
        try {
            String lowerName = originalFilename != null ? originalFilename.toLowerCase() : "";
            String suffix = ".png";
            if (lowerName.endsWith(".pdf")) suffix = ".pdf";
            else if (lowerName.endsWith(".jpg")) suffix = ".jpg";
            else if (lowerName.endsWith(".jpeg")) suffix = ".jpeg";

            tempFile = File.createTempFile("billstack_ocr_", suffix);
            if (imageStream != null) {
                try (OutputStream os = new FileOutputStream(tempFile)) {
                    imageStream.transferTo(os);
                }
            }

            // 1. PURE-JAVA PDF EXTRACTION via Apache PDFBox (runs natively inside Docker/Render in ~30ms!)
            if (".pdf".equals(suffix) && tempFile.length() > 0) {
                OcrResultDto pdfResult = extractWithPdfBox(tempFile);
                if (pdfResult != null && pdfResult.getRawText() != null && !pdfResult.getRawText().isBlank()) {
                    log.info("PDFBox extraction succeeded (confidence: {}, vendor: {}, total: {}, tax: {}, invNo: {})",
                            pdfResult.getOverallConfidence(), pdfResult.getVendorName(),
                            pdfResult.getTotalAmount(), pdfResult.getTaxAmount(), pdfResult.getReceiptNumber());
                    return pdfResult;
                }
            }

            // 2. Python OCR fallback (for scanned PDFs & JPG/PNG photos on hosts where Python + EasyOCR exist)
            File scriptFile = findScriptFile();
            if (scriptFile != null && scriptFile.exists() && tempFile.length() > 0) {
                OcrResultDto ocrResult = runOcrProcess(scriptFile.getAbsolutePath(), tempFile.getAbsolutePath());
                if (ocrResult != null && ocrResult.getRawText() != null && !ocrResult.getRawText().trim().isEmpty()) {
                    log.info("Python OCR extraction succeeded (confidence: {}, vendor: {}, total: {})",
                            ocrResult.getOverallConfidence(), ocrResult.getVendorName(), ocrResult.getTotalAmount());
                    return ocrResult;
                }
            }
        } catch (Exception e) {
            log.warn("OCR processing error for '{}': {}", originalFilename, e.getMessage());
        } finally {
            if (tempFile != null && tempFile.exists()) {
                try {
                    tempFile.delete();
                } catch (Exception ignored) {}
            }
        }

        // 3. NEVER fabricate fake vendor/amount mock data in production!
        log.warn("Could not automatically extract text from '{}'. Marking NEEDS_REVIEW without fake data.", originalFilename);
        OcrResultDto emptyResult = new OcrResultDto();
        emptyResult.setRawText("Automatic extraction could not read this document. Please review and enter the receipt details manually.");
        emptyResult.setCurrency("INR");
        emptyResult.setOverallConfidence(BigDecimal.ZERO);
        emptyResult.setFieldConfidences(new HashMap<>());
        return emptyResult;
    }

    /**
     * Pure-Java digital PDF text extraction preserving visual row layout via PDFBox sortByPosition.
     * Package-visible for direct unit testing.
     */
    OcrResultDto extractWithPdfBox(File pdfFile) {
        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            if (document.isEncrypted()) {
                log.warn("PDF document is encrypted and cannot be extracted without password.");
                return null;
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setStartPage(1);
            stripper.setEndPage(Math.min(document.getNumberOfPages(), 5));
            String rawText = stripper.getText(document);

            if (rawText == null) return null;
            String cleaned = rawText.replace('\u00A0', ' ').trim();
            long alnum = cleaned.chars().filter(Character::isLetterOrDigit).count();
            if (alnum < 20) {
                log.info("PDF appears to be scanned/image-only ({} alphanumeric chars); trying OCR fallback.", alnum);
                return null;
            }

            OcrResultDto dto = parser.parseText(cleaned);
            // Digital PDF text has near-100% character fidelity, so blend parser completeness (75%) + 98% text fidelity (25%)
            double parserConf = dto.getOverallConfidence() != null ? dto.getOverallConfidence().doubleValue() : 0.0;
            double blended = (parserConf * 0.75) + (98.0 * 0.25);
            dto.setOverallConfidence(BigDecimal.valueOf(blended).setScale(2, RoundingMode.HALF_UP));
            return dto;
        } catch (Exception ex) {
            log.warn("PDFBox extraction failed: {}", ex.getMessage());
            return null;
        }
    }

    private OcrResultDto runOcrProcess(String scriptPath, String imagePath) {
        String pythonExe = findPythonExecutable();
        Process process = null;
        try {
            log.info("Executing OCR script with python '{}': {} {}", pythonExe, scriptPath, imagePath);
            ProcessBuilder pb = new ProcessBuilder(pythonExe, scriptPath, imagePath);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.environment().put("PYTHONUTF8", "1");
            pb.redirectErrorStream(true);
            process = pb.start();

            StringBuilder output = new StringBuilder();
            Process finalProcess = process;
            Thread readerThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(finalProcess.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        output.append(line).append("\n");
                    }
                } catch (IOException ignored) {}
            });
            readerThread.setDaemon(true);
            readerThread.start();

            boolean finished = process.waitFor(OCR_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                log.warn("OCR script timed out after {} seconds. Terminating process.", OCR_TIMEOUT_SECONDS);
                process.destroyForcibly();
                return null;
            }
            readerThread.join(2000);

            int exitCode = process.exitValue();
            String stdout = output.toString().trim();
            if (exitCode == 0) {
                int jsonStart = stdout.indexOf('{');
                int jsonEnd = stdout.lastIndexOf('}');
                if (jsonStart >= 0 && jsonEnd > jsonStart) {
                    String jsonStr = stdout.substring(jsonStart, jsonEnd + 1);
                    JsonNode node = objectMapper.readTree(jsonStr);

                    if ("SUCCESS".equalsIgnoreCase(node.path("status").asText())) {
                        String rawText = node.path("extractedText").asText("");
                        OcrResultDto dto = parser.parseText(rawText);

                        double parserConf = dto.getOverallConfidence() != null
                                ? dto.getOverallConfidence().doubleValue() : 0.0;
                        double engineConf = node.path("confidence").asDouble(parserConf);
                        double blended = (parserConf * 0.70) + (engineConf * 0.30);
                        dto.setOverallConfidence(BigDecimal.valueOf(blended).setScale(2, RoundingMode.HALF_UP));
                        return dto;
                    } else {
                        log.warn("OCR script returned non-success status: {}", node.path("error").asText());
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Python OCR unavailable or failed: {}", e.getMessage());
            if (process != null) {
                process.destroyForcibly();
            }
        }
        return null;
    }

    private String findPythonExecutable() {
        String[] candidates = {
                "C:\\Python313\\python.exe",
                "C:\\Python312\\python.exe",
                "C:\\Python311\\python.exe",
                "python3",
                "python"
        };
        for (String candidate : candidates) {
            File f = new File(candidate);
            if (f.exists() && f.isFile()) {
                return candidate;
            }
        }
        return "python";
    }

    private File findScriptFile() {
        File f1 = new File("backend/src/main/resources/scripts/paddle_ocr_runner.py");
        if (f1.exists()) return f1;

        File f2 = new File("src/main/resources/scripts/paddle_ocr_runner.py");
        if (f2.exists()) return f2;

        try {
            var resource = getClass().getClassLoader().getResource("scripts/paddle_ocr_runner.py");
            if (resource != null) {
                return new File(resource.getFile());
            }
        } catch (Exception ignored) {}

        return null;
    }
}
