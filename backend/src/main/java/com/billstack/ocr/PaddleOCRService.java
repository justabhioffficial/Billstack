package com.billstack.ocr;

import com.billstack.dto.OcrResultDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class PaddleOCRService implements OCRService {

    private static final Logger log = LoggerFactory.getLogger(PaddleOCRService.class);
    private static final long OCR_TIMEOUT_SECONDS = 45L;

    private final ReceiptTextParser parser;
    private final MockOCRService mockFallbackService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PaddleOCRService(ReceiptTextParser parser, MockOCRService mockFallbackService) {
        this.parser = parser;
        this.mockFallbackService = mockFallbackService;
    }

    @Override
    public OcrResultDto processReceipt(InputStream imageStream, String originalFilename) {
        File tempFile = null;
        try {
            String suffix = ".png";
            if (originalFilename != null) {
                String lower = originalFilename.toLowerCase();
                if (lower.endsWith(".pdf")) suffix = ".pdf";
                else if (lower.endsWith(".jpg")) suffix = ".jpg";
                else if (lower.endsWith(".jpeg")) suffix = ".jpeg";
            }

            tempFile = File.createTempFile("billstack_ocr_", suffix);
            try (OutputStream os = new FileOutputStream(tempFile)) {
                imageStream.transferTo(os);
            }

            File scriptFile = findScriptFile();
            if (scriptFile != null && scriptFile.exists()) {
                OcrResultDto ocrResult = runOcrProcess(scriptFile.getAbsolutePath(), tempFile.getAbsolutePath());
                if (ocrResult != null && ocrResult.getRawText() != null && !ocrResult.getRawText().trim().isEmpty()) {
                    log.info("OCR extraction completed successfully (confidence: {}, vendor: {}, total: {})",
                            ocrResult.getOverallConfidence(), ocrResult.getVendorName(), ocrResult.getTotalAmount());
                    return ocrResult;
                }
            }
        } catch (Exception e) {
            log.warn("OCR processing exception, falling back: {}", e.getMessage());
        } finally {
            if (tempFile != null && tempFile.exists()) {
                try {
                    tempFile.delete();
                } catch (Exception ignored) {}
            }
        }

        try (ByteArrayInputStream fallbackStream = new ByteArrayInputStream(new byte[0])) {
            return mockFallbackService.processReceipt(fallbackStream, originalFilename);
        } catch (Exception ex) {
            return mockFallbackService.processReceipt(null, originalFilename);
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

            // Read stdout on background thread so process cannot block on full pipe buffer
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

                        // Blend parser field-completeness confidence (70%) with OCR engine text confidence (30%)
                        double parserConf = dto.getOverallConfidence() != null
                                ? dto.getOverallConfidence().doubleValue() : 0.0;
                        double engineConf = node.path("confidence").asDouble(parserConf);
                        double blended = (parserConf * 0.70) + (engineConf * 0.30);
                        dto.setOverallConfidence(BigDecimal.valueOf(blended).setScale(2, RoundingMode.HALF_UP));
                        return dto;
                    } else {
                        log.warn("OCR script returned non-success status: {}", node.path("error").asText());
                    }
                } else {
                    log.warn("OCR script output did not contain valid JSON: {}", stdout);
                }
            } else {
                log.warn("OCR script exited with code {}. Output: {}", exitCode, stdout);
            }
        } catch (Exception e) {
            log.warn("Error running OCR python script: {}", e.getMessage());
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
