package tk.tahri.eval.desktop.document.services;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.ChecksumException;
import com.google.zxing.DecodeHintType;
import com.google.zxing.FormatException;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.pdf417.PDF417Reader;
import org.apache.commons.io.FileUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppPaths;
import tk.tahri.eval.desktop.document.dto.Barcode;
import tk.tahri.eval.desktop.document.dto.MarkLocation;
import tk.tahri.eval.desktop.document.dto.TaskProgress;
import tk.tahri.eval.desktop.document.dto.TaskProgressTracker;
import tk.tahri.eval.desktop.document.entities.Setting;
import tk.tahri.eval.desktop.document.entities.UncorrectedPage;
import tk.tahri.eval.desktop.document.entities.UncorrectedPageSource;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintAnswer;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPage;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPaperAssessment;
import tk.tahri.eval.desktop.document.entities.blueprint.QuestionState;
import tk.tahri.eval.desktop.document.repositories.BlueprintPaperAssessmentRepository;
import tk.tahri.eval.desktop.document.vision.GrayImage;
import tk.tahri.eval.desktop.document.vision.VisionOps;
import tk.tahri.eval.desktop.document.vision.VisionOps.ConnectedComponent;
import tk.tahri.eval.desktop.document.vision.VisionOps.Point2d;
import tk.tahri.eval.desktop.document.vision.VisionOps.QuestionAnnotation;
import tk.tahri.eval.desktop.document.vision.VisionOps.RectI;
import tk.tahri.eval.desktop.document.vision.VisionOps.ThresholdMode;
import tk.tahri.eval.desktop.exception.NotFoundException;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.repository.EvaluationRepository;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.function.Consumer;

public class DocumentProcessingService {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessingService.class);
    private static final double[] BARCODE_ROTATION_ANGLES = {-3.0, 3.0, -6.0, 6.0, -10.0, 10.0};

    private record CornerData(Point2d point, RectI rect, List<MarkLocation> markLocations) {
    }

    private final Map<DecodeHintType, Object> hints = Map.of(
            DecodeHintType.TRY_HARDER, Boolean.TRUE
    );

    private final int padding = (int) Setting.padding;
    private final EvaluationRepository evaluationRepository;
    private final BlueprintPaperAssessmentRepository blueprintPaperAssessmentRepository;
    private final UncorrectedPageService uncorrectedPageService;
    private final CheckboxClassifier checkboxClassifier;
    private final String uploadDirPath;

    public record ProcessingResult(int totalPages, int correctedPages, int uncorrectedPages) {
    }

    public record ReannotationResult(int reannotatedPages, int missingPages) {
    }

    public DocumentProcessingService(EvaluationRepository evaluationRepository,
                                     BlueprintPaperAssessmentRepository blueprintPaperAssessmentRepository,
                                     UncorrectedPageService uncorrectedPageService,
                                     CheckboxClassifier checkboxClassifier) {
        this.evaluationRepository = evaluationRepository;
        this.blueprintPaperAssessmentRepository = blueprintPaperAssessmentRepository;
        this.uncorrectedPageService = uncorrectedPageService;
        this.checkboxClassifier = checkboxClassifier;
        this.uploadDirPath = AppPaths.getUploadDir().toString();
    }

    public ProcessingResult processScanFile(String groupId, String evaluationId, File file,
                                            Consumer<String> statusConsumer,
                                            Consumer<Double> progressConsumer) throws IOException {
        TaskProgressTracker tracker = new TaskProgressTracker(tp -> {
            if (statusConsumer != null) {
                statusConsumer.accept(tp.stageTitle() + " : " + tp.currentDetail());
            }
            if (progressConsumer != null) {
                progressConsumer.accept(tp.progressRatio());
            }
        });
        return processScanFile(groupId, evaluationId, file, tracker);
    }

    public ProcessingResult processScanFile(String groupId, String evaluationId, File file,
                                            Consumer<TaskProgress> progressConsumer) throws IOException {
        TaskProgressTracker tracker = new TaskProgressTracker(progressConsumer);
        return processScanFile(groupId, evaluationId, file, tracker);
    }

    public ProcessingResult processScanFile(String groupId, String evaluationId, File file,
                                            TaskProgressTracker tracker) throws IOException {
        var evaluation = evaluationRepository.findById(evaluationId)
                .filter(e -> groupId.equals(e.groupId()))
                .orElseThrow(() -> new NotFoundException("Évaluation introuvable : " + evaluationId));

        var evalDir = Path.of(uploadDirPath).resolve("evaluations").resolve(evaluationId);
        Files.createDirectories(evalDir.resolve("files"));
        Files.createDirectories(evalDir.resolve("pages"));
        Files.createDirectories(evalDir.resolve("aligned"));
        Files.createDirectories(evalDir.resolve("corrected"));

        Path target = evalDir.resolve("files").resolve("scan_" + UUID.randomUUID() + "_" + file.getName());
        Files.copy(file.toPath(), target, StandardCopyOption.REPLACE_EXISTING);

        saveEachDocumentPageAsImage(target, evalDir, evaluationId, tracker);

        return loadAndProcessPages(groupId, evalDir, evaluation, tracker);
    }

    private void saveEachDocumentPageAsImage(Path file, Path root, String evaluationId,
                                             TaskProgressTracker tracker) throws IOException {
        var pages = root.resolve("pages");
        Files.createDirectories(pages);

        try (var walk = Files.walk(pages)) {
            walk.filter(Files::isRegularFile).forEach(path -> FileUtils.deleteQuietly(path.toFile()));
        }
        this.uncorrectedPageService.deleteByEvaluationId(evaluationId);

        String lower = file.toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) {
            try (var document = Loader.loadPDF(file.toFile())) {
                var pdfRenderer = new PDFRenderer(document);
                int numberOfPages = document.getNumberOfPages();
                if (tracker != null) {
                    tracker.setStage("Phase 1/2 : Extraction haute résolution des pages", numberOfPages, 0.0, 0.30);
                }
                for (int i = 0; i < numberOfPages; ++i) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new IOException("Traitement interrompu par l'utilisateur.");
                    }
                    var image = pdfRenderer.renderImageWithDPI(i, 300, ImageType.GRAY);
                    var path = pages.resolve("page_" + String.format("%04d", i + 1) + "_" + UUID.randomUUID() + ".png");
                    ImageIO.write(image, "png", path.toFile());
                    if (tracker != null) {
                        tracker.updateStep(i + 1, "Page " + (i + 1) + " / " + numberOfPages + " extraite (300 DPI)");
                    }
                }
            }
        } else {
            if (tracker != null) {
                tracker.setStage("Phase 1/2 : Préparation de l'image", 1, 0.0, 0.30);
            }
            var path = pages.resolve("page_0001_" + UUID.randomUUID() + ".png");
            Files.copy(file, path);
            if (tracker != null) {
                tracker.updateStep(1, "Image prête pour analyse");
            }
        }
    }

    private ProcessingResult loadAndProcessPages(String groupId, Path evalDir, Evaluation evaluation,
                                                 TaskProgressTracker tracker) throws IOException {
        var path = evalDir.resolve("pages");
        String evaluationId = evaluation.getId();

        try (var filesStream = Files.list(path)) {
            var files = filesStream.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            int total = files.size();
            int current = 0;
            int correctedCount = 0;
            int uncorrectedCount = 0;

            if (tracker != null) {
                tracker.setStage("Phase 2/2 : Reconnaissance optique et détection OMR", total, 0.30, 0.70);
            }

            for (var file : files) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new IOException("Traitement interrompu par l'utilisateur.");
                }
                current++;
                if (tracker != null) {
                    tracker.updateStep(current, "Analyse optique de la page " + current + " / " + total + "...");
                }

                try {
                    GrayImage image = GrayImage.fromFile(file);
                    if (image == null) {
                        log.warn("Impossible de lire le fichier image : {}", file);
                        uncorrectedCount++;
                        if (tracker != null) {
                            tracker.recordWarning();
                        }
                        continue;
                    }

                    if (image.width() > image.height()) {
                        image = image.rotate90Clockwise();
                    }

                    int scaledW = (int) Math.round(PDRectangle.A4.getWidth() * 2);
                    int scaledH = (int) Math.round(PDRectangle.A4.getHeight() * 2);
                    GrayImage scaledImage = VisionOps.resizeBilinear(image, scaledW, scaledH);

                    var opPage = convertImageToBirdEyeView(scaledImage);

                    if (opPage.isEmpty()) {
                        if (isBlankPage(scaledImage)) {
                            log.info("Page {} détectée comme vierge, ignorée.", file.getFileName());
                            FileUtils.deleteQuietly(file.toFile());
                            if (tracker != null) {
                                tracker.recordSuccess();
                            }
                            continue;
                        }
                        this.saveUncorrectedPage(groupId, evaluationId, file.getFileName().toString(), UncorrectedPageSource.MARKS_ERROR);
                        uncorrectedCount++;
                        if (tracker != null) {
                            tracker.recordWarning();
                        }
                        continue;
                    }

                    GrayImage page = opPage.get();
                    var data = detectTheBarCode(page);
                    if (data.isPresent()) {
                        var isCorrected = correctTheQuestions(groupId, evaluation, file.getFileName().toString(), evalDir, page, data.get());
                        if (isCorrected) {
                            FileUtils.deleteQuietly(file.toFile());
                            correctedCount++;
                            if (tracker != null) {
                                tracker.recordSuccess();
                            }
                        } else {
                            uncorrectedCount++;
                            if (tracker != null) {
                                tracker.recordWarning();
                            }
                        }
                    } else {
                        GrayImage rotatedImage = page.rotate180();
                        data = detectTheBarCode(rotatedImage);
                        if (data.isPresent()) {
                            var isCorrected = correctTheQuestions(groupId, evaluation, file.getFileName().toString(), evalDir, rotatedImage, data.get());
                            if (isCorrected) {
                                FileUtils.deleteQuietly(file.toFile());
                                correctedCount++;
                                if (tracker != null) {
                                    tracker.recordSuccess();
                                }
                            } else {
                                uncorrectedCount++;
                                if (tracker != null) {
                                    tracker.recordWarning();
                                }
                            }
                        } else {
                            this.saveUncorrectedPage(groupId, evaluationId, file.getFileName().toString(), UncorrectedPageSource.BARCODE_ERROR);
                            uncorrectedCount++;
                            if (tracker != null) {
                                tracker.recordWarning();
                            }
                        }
                    }
                } catch (Exception e) {
                    log.error("Échec du traitement de la page : {}", file.getFileName(), e);
                    this.saveUncorrectedPage(groupId, evaluationId, file.getFileName().toString(), UncorrectedPageSource.BARCODE_ERROR);
                    uncorrectedCount++;
                    if (tracker != null) {
                        tracker.recordWarning();
                    }
                }
            }

            if (correctedCount > 0) {
                evaluationRepository.findById(evaluationId).ifPresent(eval -> {
                    if (eval.getState() != EvaluationState.ARCHIVED) {
                        eval.setState(EvaluationState.ARCHIVED);
                        evaluationRepository.save(eval);
                    }
                });
            }

            if (tracker != null) {
                tracker.setComplete("Correction terminée : " + correctedCount + " page(s) corrigée(s), " + uncorrectedCount + " rejetée(s).");
            }
            return new ProcessingResult(total, correctedCount, uncorrectedCount);
        }
    }

    private Optional<GrayImage> convertImageToBirdEyeView(GrayImage scaledImage) {
        try {
            GrayImage imageToProcess = scaledImage.width() > scaledImage.height()
                    ? scaledImage.rotate90Clockwise()
                    : scaledImage;

            final int roiSize = Math.min(200, Math.min(imageToProcess.width(), imageToProcess.height()));

            final var cornerData = List.of(
                    new CornerData(new Point2d(0, 0), new RectI(0, 0, roiSize, roiSize), new ArrayList<>()),
                    new CornerData(new Point2d(imageToProcess.width(), 0), new RectI(imageToProcess.width() - roiSize, 0, roiSize, roiSize), new ArrayList<>()),
                    new CornerData(new Point2d(0, imageToProcess.height()), new RectI(0, imageToProcess.height() - roiSize, roiSize, roiSize), new ArrayList<>()),
                    new CornerData(new Point2d(imageToProcess.width(), imageToProcess.height()), new RectI(imageToProcess.width() - roiSize, imageToProcess.height() - roiSize, roiSize, roiSize), new ArrayList<>())
            );

            for (var corner : cornerData) {
                GrayImage roi = imageToProcess.subImage(corner.rect());
                findMarkInRoi(roi, corner.point(), corner.rect().x(), corner.rect().y())
                        .ifPresent(corner.markLocations()::add);
            }

            Point2d tl = cornerData.getFirst().markLocations().isEmpty() ? null : new Point2d(cornerData.getFirst().markLocations().getFirst().x(), cornerData.getFirst().markLocations().getFirst().y());
            Point2d tr = cornerData.get(1).markLocations().isEmpty() ? null : new Point2d(cornerData.get(1).markLocations().getFirst().x(), cornerData.get(1).markLocations().getFirst().y());
            Point2d bl = cornerData.get(2).markLocations().isEmpty() ? null : new Point2d(cornerData.get(2).markLocations().getFirst().x(), cornerData.get(2).markLocations().getFirst().y());
            Point2d br = cornerData.getLast().markLocations().isEmpty() ? null : new Point2d(cornerData.getLast().markLocations().getFirst().x(), cornerData.getLast().markLocations().getFirst().y());

            int count = (tl != null ? 1 : 0) + (tr != null ? 1 : 0) + (bl != null ? 1 : 0) + (br != null ? 1 : 0);
            if (count < 3) {
                return Optional.empty();
            }

            if (count == 3) {
                Point2d estimated;
                if (tl == null) {
                    if (!validateThreeCornersGeometry(br, bl, tr)) {
                        return Optional.empty();
                    }
                    estimated = new Point2d(tr.x() + bl.x() - br.x(), tr.y() + bl.y() - br.y());
                    tl = searchMarkInEstimatedRegion(imageToProcess, estimated);
                } else if (tr == null) {
                    if (!validateThreeCornersGeometry(bl, br, tl)) {
                        return Optional.empty();
                    }
                    estimated = new Point2d(tl.x() + br.x() - bl.x(), tl.y() + br.y() - bl.y());
                    tr = searchMarkInEstimatedRegion(imageToProcess, estimated);
                } else if (bl == null) {
                    if (!validateThreeCornersGeometry(tr, tl, br)) {
                        return Optional.empty();
                    }
                    estimated = new Point2d(tl.x() + br.x() - tr.x(), tl.y() + br.y() - tr.y());
                    bl = searchMarkInEstimatedRegion(imageToProcess, estimated);
                } else {
                    if (!validateThreeCornersGeometry(tl, tr, bl)) {
                        return Optional.empty();
                    }
                    estimated = new Point2d(tr.x() + bl.x() - tl.x(), tr.y() + bl.y() - tl.y());
                    br = searchMarkInEstimatedRegion(imageToProcess, estimated);
                }
            }

            Point2d[] src = {tl, tr, bl, br};

            double width = PDRectangle.A4.getWidth() - (Setting.margin * 2);
            double height = PDRectangle.A4.getHeight() - (Setting.margin * 2);
            Point2d[] dst = {
                    new Point2d(padding, padding),
                    new Point2d(padding + (width * 2), padding),
                    new Point2d(padding, padding + (height * 2)),
                    new Point2d(padding + (width * 2), padding + (height * 2))
            };

            double[] invH = VisionOps.computeInverseHomography(src, dst);
            int dstW = (int) Math.round((width + padding) * 2);
            int dstH = (int) Math.round((height + padding) * 2);
            return Optional.of(VisionOps.warpPerspective(imageToProcess, invH, dstW, dstH));
        } catch (Exception e) {
            log.error("Erreur lors de la conversion vue perspective", e);
            return Optional.empty();
        }
    }

    private Optional<MarkLocation> findMarkInRoi(GrayImage roi, Point2d origin, int offsetX, int offsetY) {
        GrayImage blurImage = VisionOps.gaussianBlur5x5(roi);

        boolean[] binaryImage = VisionOps.thresholdInverted(blurImage, new ThresholdMode.Otsu());
        var mark = extractMarkFromBinary(binaryImage, roi.width(), roi.height(), origin, offsetX, offsetY);

        if (mark.isEmpty()) {
            binaryImage = VisionOps.thresholdInverted(blurImage, new ThresholdMode.AdaptiveGaussian(25, 10.0));
            mark = extractMarkFromBinary(binaryImage, roi.width(), roi.height(), origin, offsetX, offsetY);
        }

        return mark;
    }

    private Optional<MarkLocation> extractMarkFromBinary(boolean[] binaryImage, int width, int height,
                                                         Point2d origin, int offsetX, int offsetY) {
        List<ConnectedComponent> components = VisionOps.findConnectedComponents(binaryImage, width, height);

        MarkLocation bestMark = null;
        double minDistance = Double.MAX_VALUE;

        for (ConnectedComponent comp : components) {
            int area = comp.area();
            if (area >= 250 && area <= 3500) {
                RectI rect = comp.bounds();
                double aspectRatio = (double) rect.width() / rect.height();

                if (aspectRatio >= 0.70 && aspectRatio <= 1.40) {
                    double fillRatio = (double) area / (rect.width() * rect.height());
                    if (fillRatio >= 0.65) {
                        double cx = comp.cx() + offsetX;
                        double cy = comp.cy() + offsetY;
                        double distance = Point2D.distance(origin.x(), origin.y(), cx, cy);

                        if (distance < minDistance) {
                            minDistance = distance;
                            bestMark = new MarkLocation(cx, cy, (rect.width() + rect.height()) / 2.0);
                        }
                    }
                }
            }
        }
        return Optional.ofNullable(bestMark);
    }

    private boolean validateThreeCornersGeometry(Point2d p1, Point2d p2, Point2d p3) {
        double d12 = Point2D.distance(p1.x(), p1.y(), p2.x(), p2.y());
        double d13 = Point2D.distance(p1.x(), p1.y(), p3.x(), p3.y());
        double d23 = Point2D.distance(p2.x(), p2.y(), p3.x(), p3.y());

        double hyp = Math.max(d12, Math.max(d13, d23));
        double sideA, sideB;
        if (hyp == d23) {
            sideA = d12;
            sideB = d13;
        } else if (hyp == d13) {
            sideA = d12;
            sideB = d23;
        } else {
            sideA = d13;
            sideB = d23;
        }

        double ratio = Math.abs((sideA * sideA + sideB * sideB) - (hyp * hyp)) / (hyp * hyp);
        return ratio < 0.25;
    }

    private Point2d searchMarkInEstimatedRegion(GrayImage image, Point2d estimated) {
        int halfSize = 100;
        int x = (int) Math.max(0, Math.min(image.width() - (2 * halfSize), estimated.x() - halfSize));
        int y = (int) Math.max(0, Math.min(image.height() - (2 * halfSize), estimated.y() - halfSize));

        GrayImage roi = image.subImage(new RectI(x, y, 2 * halfSize, 2 * halfSize));
        var mark = findMarkInRoi(roi, new Point2d(halfSize, halfSize), x, y);

        return mark.map(m -> new Point2d(m.x(), m.y())).orElse(estimated);
    }

    private boolean isBlankPage(GrayImage image) {
        return image.mean() > 248.0;
    }

    private Optional<Barcode> detectTheBarCode(GrayImage page) {
        int y = Math.max(0, (int) (page.height() * 0.84));
        int h = page.height() - y;
        int x = 0;
        int w = Math.min(page.width(), (int) (page.width() * 0.52));

        GrayImage roi = page.subImage(new RectI(x, y, w, h));
        GrayImage resized = VisionOps.resizeBilinear(roi, (int) Math.round(w * 1.5), (int) Math.round(h * 1.5));

        var reader = new PDF417Reader();
        var text = decodePdf417(resized, reader);
        if (text.isPresent()) {
            var barcode = parseBarcode(text.get());
            if (barcode.isPresent()) {
                return barcode;
            }
        }

        for (double angle : BARCODE_ROTATION_ANGLES) {
            GrayImage rotated = VisionOps.rotateAffine(resized, angle);
            text = decodePdf417(rotated, reader);
            if (text.isPresent()) {
                var barcode = parseBarcode(text.get());
                if (barcode.isPresent()) {
                    return barcode;
                }
            }
        }

        return Optional.empty();
    }

    private Optional<Barcode> parseBarcode(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String clean = text.trim();
        int lastDash = clean.lastIndexOf('-');
        if (lastDash > 0 && lastDash < clean.length() - 1) {
            String blueprintId = clean.substring(0, lastDash);
            String pageStr = clean.substring(lastDash + 1);
            try {
                int pageNumber = Integer.parseInt(pageStr);
                return Optional.of(new Barcode(blueprintId, pageNumber));
            } catch (NumberFormatException e) {
                log.error("Numéro de page invalide dans le code-barres : '{}'", text);
            }
        }
        return Optional.empty();
    }

    private Optional<String> decodePdf417(GrayImage image, PDF417Reader reader) {
        try {
            var source = new GrayscaleLuminanceSource(image.width(), image.height(), image.pixels());
            var binaryBitmap = new BinaryBitmap(new HybridBinarizer(source));

            try {
                reader.reset();
                var result = reader.decode(binaryBitmap, this.hints);
                return Optional.of(result.getText());
            } catch (com.google.zxing.NotFoundException | ChecksumException | FormatException _) {
                // Retry with GlobalHistogramBinarizer
            }

            binaryBitmap = new BinaryBitmap(new GlobalHistogramBinarizer(source));
            try {
                reader.reset();
                var result = reader.decode(binaryBitmap, this.hints);
                return Optional.of(result.getText());
            } catch (com.google.zxing.NotFoundException | ChecksumException | FormatException _) {
                // Barcode not found
            }

            return Optional.empty();
        } catch (Exception _) {
            return Optional.empty();
        }
    }

    private boolean correctTheQuestions(String groupId, Evaluation evaluation, String fileName, Path evalDir, GrayImage page, Barcode barcode) {
        String evaluationId = evaluation != null ? evaluation.getId() : null;
        var opBlueprintAssessment = blueprintPaperAssessmentRepository.findByIdAndGroupId(barcode.blueprintAssessmentId(), groupId);
        if (opBlueprintAssessment.isPresent()) {
            var blueprintAssessment = opBlueprintAssessment.get();

            var opBlueprintPage = blueprintAssessment.blueprintPages.stream()
                    .filter(blueprintPage -> blueprintPage.number != null && blueprintPage.number == barcode.pageNumber())
                    .findFirst();

            if (opBlueprintPage.isPresent()) {
                var blueprintPage = opBlueprintPage.get();

                List<GrayImage> crops = new ArrayList<>();
                List<BlueprintAnswer> allAnswers = new ArrayList<>();

                for (var blueprintQuestion : blueprintPage.blueprintQuestions) {
                    for (var blueprintAnswer : blueprintQuestion.blueprintAnswers) {
                        final int x = (int) Math.round(getX(blueprintAnswer) - (28 - (Setting.checkBox * 2)) / 2);
                        final int y = (int) Math.round(getY(blueprintAnswer) - (28 - (Setting.checkBox * 2)) / 2);
                        crops.add(page.safeCrop28(x, y));
                        allAnswers.add(blueprintAnswer);
                    }
                }

                int[] predictedClasses = checkboxClassifier.predictClasses(crops);
                for (int i = 0; i < allAnswers.size(); i++) {
                    var blueprintAnswer = allAnswers.get(i);
                    int predictedClassId = predictedClasses[i];
                    blueprintAnswer.response = checkboxClassifier.isChecked(predictedClassId);
                }

                for (var blueprintQuestion : blueprintPage.blueprintQuestions) {
                    if (evaluation != null && evaluation.sameScore()) {
                        blueprintQuestion.scoreIfCorrect = evaluation.defaultScoreIfCorrect();
                        blueprintQuestion.scoreIfEmpty = evaluation.defaultScoreIfEmpty();
                        blueprintQuestion.scoreIfIncorrect = evaluation.defaultScoreIfIncorrect();
                    }
                    blueprintQuestion.markAsCorrectedAndSetQuestionState();
                }
                blueprintPage.markAsCorrected();
                blueprintPaperAssessmentRepository.save(blueprintAssessment);

                saveAlignedPage(evalDir, page, blueprintPage.id);
                markOnThePageTheQuestionsStateAndSave(evalDir, page, blueprintPage, evaluation);
            } else {
                this.saveUncorrectedPage(groupId, evaluationId, fileName, UncorrectedPageSource.PAGE_NOT_BELONG);
                return false;
            }
        } else {
            this.saveUncorrectedPage(groupId, evaluationId, fileName, UncorrectedPageSource.PAGE_NOT_BELONG);
            return false;
        }
        return true;
    }

    private static float getY(BlueprintAnswer blueprintAnswer) {
        return (PDRectangle.A4.getHeight() - blueprintAnswer.y - Setting.margin - (Setting.checkBox / 2)) * 2 + Setting.padding;
    }

    private static float getX(BlueprintAnswer blueprintAnswer) {
        return (blueprintAnswer.x - Setting.margin - (Setting.checkBox / 2)) * 2 + Setting.padding;
    }

    private void saveAlignedPage(Path evalDir, GrayImage alignedGrayPage, String blueprintPageId) {
        if (alignedGrayPage == null || blueprintPageId == null) {
            return;
        }
        try {
            Path alignedDir = evalDir.resolve("aligned");
            Files.createDirectories(alignedDir);
            Path alignedPath = alignedDir.resolve(blueprintPageId + ".jpg");
            alignedGrayPage.writeJpeg(alignedPath);
        } catch (Exception e) {
            log.warn("Impossible de sauvegarder la page redressée vierge {} : {}", blueprintPageId, e.getMessage());
        }
    }

    /**
     * Régénère les images annotées (corrected/<pageId>.jpg) pour un ensemble de pages impactées
     * par une correction a posteriori de clé de réponse.
     * Utilise en priorité les pages redressées vierges (aligned/), et bascule automatiquement
     * sur les scans archivés (files/) pour les évaluations scannées avant cette fonctionnalité.
     */
    public ReannotationResult reannotatePages(String groupId,
                                              String evaluationId,
                                              Set<String> pageIds,
                                              TaskProgressTracker tracker) throws IOException {
        if (pageIds == null || pageIds.isEmpty()) {
            if (tracker != null) {
                tracker.setComplete("Aucune copie annotée à régénérer.");
            }
            return new ReannotationResult(0, 0);
        }

        Evaluation evaluation = evaluationRepository.findById(evaluationId)
                .filter(e -> groupId.equals(e.groupId()))
                .orElseThrow(() -> new NotFoundException("Évaluation introuvable : " + evaluationId));

        List<BlueprintPaperAssessment> assessments =
                blueprintPaperAssessmentRepository.findByGroupIdAndEvaluationId(groupId, evaluationId);

        Map<String, BlueprintPage> targetPagesById = new LinkedHashMap<>();
        Map<String, BlueprintPage> missingByBarcodeKey = new LinkedHashMap<>();

        for (BlueprintPaperAssessment assessment : assessments) {
            if (assessment.blueprintPages == null) continue;
            for (BlueprintPage page : assessment.blueprintPages) {
                if (page.id != null && pageIds.contains(page.id)) {
                    targetPagesById.put(page.id, page);
                    if (assessment.getId() != null && page.number != null) {
                        missingByBarcodeKey.put(assessment.getId() + "-" + page.number, page);
                    }
                }
            }
        }

        if (targetPagesById.isEmpty()) {
            if (tracker != null) {
                tracker.setComplete("Aucune page correspondante trouvée.");
            }
            return new ReannotationResult(0, 0);
        }

        Path evalDir = Path.of(uploadDirPath).resolve("evaluations").resolve(evaluationId);
        Path alignedDir = evalDir.resolve("aligned");
        Files.createDirectories(evalDir.resolve("corrected"));

        int totalTargets = targetPagesById.size();
        int reannotatedCount = 0;

        if (tracker != null) {
            tracker.setStage("Ré-annotation des copies corrigées", totalTargets, 0.0, 0.40);
        }

        // Phase 1 : Ré-annotation rapide depuis aligned/<pageId>.jpg
        int checked = 0;
        for (Map.Entry<String, BlueprintPage> entry : targetPagesById.entrySet()) {
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("Ré-annotation interrompue par l'utilisateur.");
            }
            checked++;
            String pageId = entry.getKey();
            BlueprintPage bpPage = entry.getValue();
            Path alignedPath = alignedDir.resolve(pageId + ".jpg");
            if (Files.exists(alignedPath)) {
                GrayImage alignedImg = GrayImage.fromFile(alignedPath);
                if (alignedImg != null) {
                    markOnThePageTheQuestionsStateAndSave(evalDir, alignedImg, bpPage, evaluation);
                    reannotatedCount++;
                    missingByBarcodeKey.values().removeIf(p -> pageId.equals(p.id));
                }
            }
            if (tracker != null) {
                tracker.updateStep(checked, "Vérification de la page " + checked + " / " + totalTargets + "...");
            }
        }

        // Phase 2 : Pour les copies scannées avant la sauvegarde dans aligned/, reconstruire depuis files/
        if (!missingByBarcodeKey.isEmpty()) {
            Path filesDir = evalDir.resolve("files");
            if (Files.isDirectory(filesDir)) {
                List<Path> scanFiles;
                try (var stream = Files.list(filesDir)) {
                    scanFiles = stream.filter(Files::isRegularFile)
                            .sorted((p1, p2) -> {
                                try {
                                    return Files.getLastModifiedTime(p2).compareTo(Files.getLastModifiedTime(p1));
                                } catch (IOException _) {
                                    return 0;
                                }
                            })
                            .toList();
                }

                if (tracker != null) {
                    tracker.setStage("Reconstruction depuis les scans archivés", Math.max(1, missingByBarcodeKey.size()), 0.40, 0.60);
                }
                int recovered = 0;

                for (Path scanFile : scanFiles) {
                    if (missingByBarcodeKey.isEmpty()) break;
                    if (Thread.currentThread().isInterrupted()) {
                        throw new IOException("Ré-annotation interrompue par l'utilisateur.");
                    }
                    String lower = scanFile.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".pdf")) {
                        try (var document = Loader.loadPDF(scanFile.toFile())) {
                            var pdfRenderer = new PDFRenderer(document);
                            int numPages = document.getNumberOfPages();
                            for (int i = 0; i < numPages && !missingByBarcodeKey.isEmpty(); i++) {
                                if (Thread.currentThread().isInterrupted()) {
                                    throw new IOException("Ré-annotation interrompue par l'utilisateur.");
                                }
                                var bufferedImage = pdfRenderer.renderImageWithDPI(i, 300, ImageType.GRAY);
                                GrayImage grayImg = GrayImage.fromBufferedImage(bufferedImage);
                                if (processRawImageForReannotation(grayImg, evalDir, evaluation, missingByBarcodeKey)) {
                                    reannotatedCount++;
                                    recovered++;
                                    if (tracker != null) {
                                        tracker.updateStep(recovered, recovered + " page(s) ré-annotée(s) depuis les scans archivés...");
                                    }
                                }
                            }
                        } catch (Exception e) {
                            log.warn("Impossible de relire le scan archivé {} pour ré-annotation : {}", scanFile.getFileName(), e.getMessage());
                        }
                    } else {
                        GrayImage grayImg = GrayImage.fromFile(scanFile);
                        if (grayImg != null && processRawImageForReannotation(grayImg, evalDir, evaluation, missingByBarcodeKey)) {
                            reannotatedCount++;
                            recovered++;
                            if (tracker != null) {
                                tracker.updateStep(recovered, recovered + " page(s) ré-annotée(s) depuis les scans archivés...");
                            }
                        }
                    }
                }
            }
        }

        int missingCount = missingByBarcodeKey.size();
        if (tracker != null) {
            tracker.setComplete("Ré-annotation terminée : " + reannotatedCount + " page(s) mise(s) à jour.");
        }
        return new ReannotationResult(reannotatedCount, missingCount);
    }

    private boolean processRawImageForReannotation(GrayImage rawGray,
                                                   Path evalDir,
                                                   Evaluation evaluation,
                                                   Map<String, BlueprintPage> missingByBarcodeKey) {
        GrayImage working = rawGray.width() > rawGray.height()
                ? rawGray.rotate90Clockwise()
                : rawGray;
        int scaledW = (int) Math.round(PDRectangle.A4.getWidth() * 2);
        int scaledH = (int) Math.round(PDRectangle.A4.getHeight() * 2);
        GrayImage scaledImage = VisionOps.resizeBilinear(working, scaledW, scaledH);

        var opPage = convertImageToBirdEyeView(scaledImage);
        if (opPage.isEmpty()) {
            return false;
        }
        GrayImage page = opPage.get();
        var barcode = detectTheBarCode(page);
        if (barcode.isPresent()) {
            return applyReannotationIfTarget(barcode.get(), page, evalDir, evaluation, missingByBarcodeKey);
        }
        GrayImage rotated180 = page.rotate180();
        barcode = detectTheBarCode(rotated180);
        if (barcode.isPresent()) {
            return applyReannotationIfTarget(barcode.get(), rotated180, evalDir, evaluation, missingByBarcodeKey);
        }
        return false;
    }

    private boolean applyReannotationIfTarget(Barcode barcode,
                                              GrayImage orientedPage,
                                              Path evalDir,
                                              Evaluation evaluation,
                                              Map<String, BlueprintPage> missingByBarcodeKey) {
        String key = barcode.blueprintAssessmentId() + "-" + barcode.pageNumber();
        BlueprintPage targetPage = missingByBarcodeKey.remove(key);
        if (targetPage == null) {
            return false;
        }
        saveAlignedPage(evalDir, orientedPage, targetPage.id);
        markOnThePageTheQuestionsStateAndSave(evalDir, orientedPage, targetPage, evaluation);
        return true;
    }

    private void markOnThePageTheQuestionsStateAndSave(Path evalDir, GrayImage result, BlueprintPage blueprintPage, Evaluation evaluation) {
        List<QuestionAnnotation> annotations = new ArrayList<>();

        blueprintPage.blueprintQuestions.forEach(question -> {
            if (question.blueprintAnswers == null || question.blueprintAnswers.isEmpty()) {
                return;
            }
            question.blueprintAnswers.sort(Comparator.comparing(blueprintAnswer -> blueprintAnswer.y));
            final double x = getX(question.blueprintAnswers.getFirst()) - 12;
            final double start = getY(question.blueprintAnswers.getFirst()) + Setting.checkBox * 2 + 6;
            final double end = getY(question.blueprintAnswers.getLast()) - 6;
            QuestionState state = Objects.requireNonNullElse(question.state, QuestionState.EMPTY);
            double scoreCorrect = (evaluation != null && evaluation.sameScore()) ? evaluation.defaultScoreIfCorrect() : question.scoreIfCorrect;
            double scoreEmpty = (evaluation != null && evaluation.sameScore()) ? evaluation.defaultScoreIfEmpty() : question.scoreIfEmpty;
            double scoreIncorrect = (evaluation != null && evaluation.sameScore()) ? evaluation.defaultScoreIfIncorrect() : question.scoreIfIncorrect;

            question.scoreIfCorrect = scoreCorrect;
            question.scoreIfEmpty = scoreEmpty;
            question.scoreIfIncorrect = scoreIncorrect;

            QuestionAnnotation ann = switch (state) {
                case CORRECT -> new QuestionAnnotation(x, start, end, new Color(0, 200, 0), formatMark(scoreCorrect));
                case EMPTY -> new QuestionAnnotation(x, start, end, new Color(255, 140, 0), formatMark(scoreEmpty));
                case INCORRECT -> new QuestionAnnotation(x, start, end, new Color(220, 0, 0), formatMark(scoreIncorrect));
            };
            annotations.add(ann);
        });

        final var pagePath = evalDir.resolve("corrected").resolve(blueprintPage.id + ".jpg");
        try {
            VisionOps.annotateAndSaveJpeg(result, annotations, pagePath);
        } catch (IOException e) {
            log.error("Impossible d'enregistrer la copie annotée {} : {}", pagePath, e.getMessage());
        }
    }

    private static String formatMark(double mark) {
        if (Math.abs(mark) < 1e-9) {
            return "0";
        }
        if (mark == (long) mark) {
            return String.valueOf((long) mark);
        }
        String formatted = String.format(Locale.US, "%.2f", mark);
        return formatted.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private void saveUncorrectedPage(String groupId, String evaluationId, String fileName, UncorrectedPageSource message) {
        var uncorrectedPage = new UncorrectedPage(groupId, evaluationId, fileName, message);
        this.uncorrectedPageService.save(uncorrectedPage);
    }

    private static final class GrayscaleLuminanceSource extends com.google.zxing.LuminanceSource {
        private final byte[] data;

        GrayscaleLuminanceSource(int width, int height, byte[] data) {
            super(width, height);
            this.data = data;
        }

        @Override
        public byte[] getRow(int y, byte[] row) {
            if (row == null || row.length < getWidth()) {
                row = new byte[getWidth()];
            }
            System.arraycopy(data, y * getWidth(), row, 0, getWidth());
            return row;
        }

        @Override
        public byte[] getMatrix() {
            return data;
        }
    }
}