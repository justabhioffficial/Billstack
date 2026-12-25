package com.billstack.ocr;

import com.billstack.dto.OcrResultDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class PaddleOCRService implements OCRService {

    private static final Logger log = LoggerFactory.getLogger(PaddleOCRService.class);
    private static final long OCR_TIMEOUT_SECONDS = 45L;
    private static final int MAX_PREPROCESS_DIM = 2200;
    private static final int MIN_PREPROCESS_WIDTH = 1200;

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

            if (tempFile.length() == 0) {
                return buildEmptyReviewResult("Uploaded file was empty.");
            }

            // 1. PURE-JAVA DIGITAL PDF EXTRACTION via Apache PDFBox (~30ms, near-100% accuracy!)
            if (".pdf".equals(suffix)) {
                OcrResultDto pdfResult = extractWithPdfBox(tempFile);
                if (pdfResult != null && pdfResult.getRawText() != null && !pdfResult.getRawText().isBlank()) {
                    log.info("PDFBox extraction succeeded (confidence: {}, vendor: {}, total: {}, tax: {}, invNo: {})",
                            pdfResult.getOverallConfidence(), pdfResult.getVendorName(),
                            pdfResult.getTotalAmount(), pdfResult.getTaxAmount(), pdfResult.getReceiptNumber());
                    return pdfResult;
                }
            }

            // 2. NATIVE TESSERACT OCR (handles JPG/PNG camera photos AND scanned PDFs natively inside Docker!)
            String tesseractExe = findTesseractExecutable();
            if (tesseractExe != null) {
                OcrResultDto tessResult = ".pdf".equals(suffix)
                        ? extractScannedPdfWithTesseract(tesseractExe, tempFile)
                        : extractImageWithTesseract(tesseractExe, tempFile);
                if (tessResult != null && tessResult.getRawText() != null && !tessResult.getRawText().isBlank()) {
                    log.info("Tesseract OCR succeeded (confidence: {}, vendor: {}, total: {}, tax: {}, invNo: {}, date: {}, mode: {})",
                            tessResult.getOverallConfidence(), tessResult.getVendorName(),
                            tessResult.getTotalAmount(), tessResult.getTaxAmount(),
                            tessResult.getReceiptNumber(), tessResult.getReceiptDate(), tessResult.getPaymentMode());
                    return tessResult;
                }
            } else {
                log.debug("Tesseract binary not found on host; checking Python OCR fallback.");
            }

            // 3. Python OCR fallback (for hosts where Python + EasyOCR are installed)
            File scriptFile = findScriptFile();
            if (scriptFile != null && scriptFile.exists()) {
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

        // 4. NEVER fabricate fake vendor/amount mock data in production!
        log.warn("Could not automatically extract text from '{}'. Marking NEEDS_REVIEW without fake data.", originalFilename);
        return buildEmptyReviewResult("Automatic extraction could not read this document. Please review and enter the receipt details manually.");
    }

    private OcrResultDto buildEmptyReviewResult(String message) {
        OcrResultDto emptyResult = new OcrResultDto();
        emptyResult.setRawText(message);
        emptyResult.setCurrency("INR");
        emptyResult.setOcrEngine("NONE");
        emptyResult.setOcrEngineConfidence(BigDecimal.ZERO);
        emptyResult.setOverallConfidence(BigDecimal.ZERO);
        emptyResult.setFieldConfidences(new HashMap<>());
        emptyResult.setFieldEvidence(new HashMap<>());
        emptyResult.setFieldParsingStatus(new HashMap<>());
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
            dto.setOcrEngine("PDFBOX");
            dto.setOcrEngineConfidence(new BigDecimal("98.00"));
            double parserConf = dto.getOverallConfidence() != null ? dto.getOverallConfidence().doubleValue() : 0.0;
            double blended = (parserConf * 0.75) + (98.0 * 0.25);
            dto.setOverallConfidence(BigDecimal.valueOf(blended).setScale(2, RoundingMode.HALF_UP));
            return dto;
        } catch (Exception ex) {
            log.warn("PDFBox extraction failed: {}", ex.getMessage());
            return null;
        }
    }

    private OcrResultDto extractScannedPdfWithTesseract(String tesseractExe, File pdfFile) {
        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            if (document.isEncrypted()) return null;
            PDFRenderer renderer = new PDFRenderer(document);
            int pages = Math.min(document.getNumberOfPages(), 3);

            StringBuilder combinedText = new StringBuilder();
            double confSum = 0.0;
            int confPages = 0;

            for (int p = 0; p < pages; p++) {
                BufferedImage rendered = renderer.renderImageWithDPI(p, 220, ImageType.GRAY);
                TesseractOutput out = runTesseractOnBufferedImage(tesseractExe, rendered);
                if (out != null && !out.text.isBlank()) {
                    if (combinedText.length() > 0) combinedText.append("\n");
                    combinedText.append(out.text);
                    if (out.confidence > 0) {
                        confSum += out.confidence;
                        confPages++;
                    }
                }
            }

            String fullText = combinedText.toString().trim();
            if (fullText.isEmpty()) return null;
            double engineConf = confPages > 0 ? (confSum / confPages) : 0.0;
            return buildBlendedDto(fullText, engineConf);
        } catch (Exception ex) {
            log.warn("Scanned PDF Tesseract OCR failed: {}", ex.getMessage());
            return null;
        }
    }

    private OcrResultDto extractImageWithTesseract(String tesseractExe, File imageFile) {
        try {
            BufferedImage img = ImageIO.read(imageFile);
            if (img == null) {
                log.warn("ImageIO could not decode image '{}'", imageFile.getName());
                return null;
            }
            TesseractOutput out = runTesseractOnBufferedImage(tesseractExe, img);
            if (out == null || out.text.isBlank()) return null;
            return buildBlendedDto(out.text, out.confidence);
        } catch (Exception ex) {
            log.warn("Image Tesseract OCR failed: {}", ex.getMessage());
            return null;
        }
    }

    private OcrResultDto buildBlendedDto(String rawText, double engineConf) {
        OcrResultDto dto = parser.parseText(rawText);
        dto.setOcrEngine("TESSERACT");
        if (engineConf > 0) {
            dto.setOcrEngineConfidence(BigDecimal.valueOf(engineConf).setScale(2, RoundingMode.HALF_UP));
        }
        double parserConf = dto.getOverallConfidence() != null ? dto.getOverallConfidence().doubleValue() : 0.0;
        double blended = engineConf > 0
                ? (parserConf * 0.72) + (engineConf * 0.28)
                : parserConf;
        dto.setOverallConfidence(BigDecimal.valueOf(blended).setScale(2, RoundingMode.HALF_UP));
        return dto;
    }

    private TesseractOutput runTesseractOnBufferedImage(String tesseractExe, BufferedImage source) {
        File prepFile = null;
        try {
            BufferedImage prepped = preprocessImageForOcr(source);
            prepFile = File.createTempFile("billstack_prep_", ".png");
            ImageIO.write(prepped, "png", prepFile);

            // Try PSM 6 first (single uniform block of text — best for receipts/invoices)
            TesseractOutput psm6 = execTesseractTsv(tesseractExe, prepFile.getAbsolutePath(), "6");
            long alnum6 = psm6 != null ? psm6.text.chars().filter(Character::isLetterOrDigit).count() : 0;

            if (psm6 != null && alnum6 >= 50 && psm6.confidence >= 60.0) {
                return psm6;
            }

            // Fallback to PSM 3 (automatic page segmentation — better for angled/multi-column photos)
            TesseractOutput psm3 = execTesseractTsv(tesseractExe, prepFile.getAbsolutePath(), "3");
            if (psm3 == null) return psm6;
            if (psm6 == null) return psm3;

            double score6 = scoreTesseractOutput(psm6);
            double score3 = scoreTesseractOutput(psm3);
            return score3 > score6 ? psm3 : psm6;
        } catch (Exception ex) {
            log.warn("Tesseract execution failed: {}", ex.getMessage());
            return null;
        } finally {
            if (prepFile != null && prepFile.exists()) {
                try {
                    prepFile.delete();
                } catch (Exception ignored) {}
            }
        }
    }

    private double scoreTesseractOutput(TesseractOutput out) {
        OcrResultDto parsed = parser.parseText(out.text);
        double pConf = parsed.getOverallConfidence() != null ? parsed.getOverallConfidence().doubleValue() : 0.0;
        return (pConf * 0.70) + (out.confidence * 0.30);
    }

    /**
     * Pure-Java lightweight receipt preprocessing: grayscale, gentle upscale if tiny,
     * cap max dimension for 512MB container safety, and percentile contrast stretch.
     */
    BufferedImage preprocessImageForOcr(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        double scale = 1.0;

        int maxDim = Math.max(w, h);
        if (maxDim > MAX_PREPROCESS_DIM) {
            scale = (double) MAX_PREPROCESS_DIM / maxDim;
        } else if (w < MIN_PREPROCESS_WIDTH && maxDim < 1800) {
            scale = Math.min(2.0, (double) MIN_PREPROCESS_WIDTH / Math.max(1, w));
        }

        int newW = Math.max(1, (int) Math.round(w * scale));
        int newH = Math.max(1, (int) Math.round(h * scale));

        BufferedImage gray = new BufferedImage(newW, newH, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gray.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, newW, newH, null);
        g.dispose();

        // Build histogram for 2%-98% percentile contrast stretch (clears camera shadows & gray paper)
        int[] hist = new int[256];
        for (int y = 0; y < newH; y++) {
            for (int x = 0; x < newW; x++) {
                int lum = gray.getRaster().getSample(x, y, 0);
                hist[lum]++;
            }
        }
        int totalPixels = newW * newH;
        int lowCut = findPercentile(hist, totalPixels, 0.02);
        int highCut = findPercentile(hist, totalPixels, 0.98);
        if (highCut <= lowCut + 20) {
            return gray;
        }

        double range = highCut - lowCut;
        for (int y = 0; y < newH; y++) {
            for (int x = 0; x < newW; x++) {
                int lum = gray.getRaster().getSample(x, y, 0);
                int stretched = (int) Math.round(((lum - lowCut) / range) * 255.0);
                if (stretched < 0) stretched = 0;
                else if (stretched > 255) stretched = 255;
                gray.getRaster().setSample(x, y, 0, stretched);
            }
        }
        return gray;
    }

    private int findPercentile(int[] hist, int total, double pct) {
        int target = (int) Math.round(total * pct);
        int acc = 0;
        for (int i = 0; i < hist.length; i++) {
            acc += hist[i];
            if (acc >= target) return i;
        }
        return hist.length - 1;
    }

    private TesseractOutput execTesseractTsv(String tesseractExe, String imagePath, String psm) {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    tesseractExe, imagePath, "stdout",
                    "--oem", "3", "--psm", psm, "-l", "eng", "tsv"
            );
            pb.environment().put("OMP_THREAD_LIMIT", "1");
            pb.redirectErrorStream(false);
            process = pb.start();

            StringBuilder stdout = new StringBuilder();
            Process pRef = process;
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(pRef.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        stdout.append(line).append('\n');
                    }
                } catch (IOException ignored) {}
            });
            reader.setDaemon(true);
            reader.start();

            // Drain stderr so Tesseract warnings never block pipe buffer
            Thread errDrain = new Thread(() -> {
                try (InputStream err = pRef.getErrorStream()) {
                    err.transferTo(OutputStream.nullOutputStream());
                } catch (IOException ignored) {}
            });
            errDrain.setDaemon(true);
            errDrain.start();

            boolean finished = process.waitFor(OCR_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                log.warn("Tesseract OCR timed out after {} seconds (psm={}).", OCR_TIMEOUT_SECONDS, psm);
                process.destroyForcibly();
                return null;
            }
            reader.join(2000);
            errDrain.join(1000);

            if (process.exitValue() != 0) {
                log.warn("Tesseract exited with code {} (psm={})", process.exitValue(), psm);
                return null;
            }

            return parseTesseractTsv(stdout.toString());
        } catch (Exception ex) {
            log.debug("Tesseract invocation error (psm={}): {}", psm, ex.getMessage());
            if (process != null) process.destroyForcibly();
            return null;
        }
    }

    /**
     * Reconstructs reading-order lines and computes average word confidence from Tesseract TSV output.
     * Package-visible for direct unit testing.
     */
    TesseractOutput parseTesseractTsv(String tsv) {
        if (tsv == null || tsv.isBlank()) return null;

        Map<String, List<String>> lineWords = new LinkedHashMap<>();
        double confSum = 0.0;
        int confCount = 0;

        String[] rows = tsv.split("\\r?\\n");
        for (int i = 1; i < rows.length; i++) {
            String[] cols = rows[i].split("\\t", -1);
            if (cols.length < 12) continue;
            if (!"5".equals(cols[0])) continue; // level 5 = word

            String word = cols[11].trim();
            if (word.isEmpty()) continue;

            String lineKey = cols[1] + ":" + cols[2] + ":" + cols[3] + ":" + cols[4];
            lineWords.computeIfAbsent(lineKey, k -> new ArrayList<>()).add(word);

            try {
                double c = Double.parseDouble(cols[10].trim());
                if (c >= 0) {
                    confSum += c;
                    confCount++;
                }
            } catch (NumberFormatException ignored) {}
        }

        StringBuilder text = new StringBuilder();
        for (List<String> words : lineWords.values()) {
            if (text.length() > 0) text.append('\n');
            text.append(String.join(" ", words));
        }

        double avgConf = confCount > 0 ? (confSum / confCount) : 0.0;
        return new TesseractOutput(text.toString(), avgConf);
    }

    private String findTesseractExecutable() {
        String[] candidates = {
                "/usr/bin/tesseract",
                "/usr/local/bin/tesseract",
                "C:\\Program Files\\Tesseract-OCR\\tesseract.exe",
                "C:\\Program Files (x86)\\Tesseract-OCR\\tesseract.exe",
                "tesseract"
        };
        for (String candidate : candidates) {
            if (candidate.contains("/") || candidate.contains("\\")) {
                File f = new File(candidate);
                if (f.exists() && f.isFile() && f.canExecute()) {
                    return candidate;
                }
            } else {
                try {
                    Process p = new ProcessBuilder(candidate, "--version").start();
                    if (p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0) {
                        return candidate;
                    }
                    p.destroyForcibly();
                } catch (Exception ignored) {}
            }
        }
        return null;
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
                        dto.setOcrEngine("PYTHON_OCR");

                        double parserConf = dto.getOverallConfidence() != null
                                ? dto.getOverallConfidence().doubleValue() : 0.0;
                        double engineConf = node.path("confidence").asDouble(-1.0);
                        if (engineConf >= 0) {
                            dto.setOcrEngineConfidence(BigDecimal.valueOf(engineConf).setScale(2, RoundingMode.HALF_UP));
                        }
                        double blended = engineConf >= 0 ? (parserConf * 0.70) + (engineConf * 0.30) : parserConf;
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

    static class TesseractOutput {
        final String text;
        final double confidence;

        TesseractOutput(String text, double confidence) {
            this.text = text;
            this.confidence = confidence;
        }
    }
}
