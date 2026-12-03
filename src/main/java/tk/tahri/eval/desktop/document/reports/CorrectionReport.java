package tk.tahri.eval.desktop.document.reports;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import tk.tahri.eval.desktop.document.Document;
import tk.tahri.eval.desktop.document.Place;
import tk.tahri.eval.desktop.document.TextAlign;
import tk.tahri.eval.desktop.document.dto.StudentDetails;
import tk.tahri.eval.desktop.document.entities.Setting;
import tk.tahri.eval.desktop.exception.FirstPageHeaderException;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.model.Evaluation;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

public class CorrectionReport extends Document {

    private static final String[] TABLE_HEADERS = {"ID", "Nom", "Prénom", "Note", "Observation"};

    private final Evaluation evaluation;
    private final Group group;
    private final List<StudentDetails> studentDetailsList;

    public CorrectionReport(Evaluation evaluation, Group group, List<StudentDetails> studentDetailsList, PDDocument document, PDFont font) {
        Objects.requireNonNull(evaluation, "L'évaluation ne peut pas être nulle");
        Objects.requireNonNull(group, "Le groupe ne peut pas être nul");
        Objects.requireNonNull(studentDetailsList, "La liste des étudiants ne peut pas être nulle");
        this.evaluation = evaluation;
        this.group = group;
        this.studentDetailsList = studentDetailsList;
        super(document, font);
    }

    private float drawFirstPageHeader(PDPageContentStream canvas) {
        try {
            var yOffset = pdRectangle.getHeight() - Setting.margin;
            var headerHeight = 0f;
            final var headerContentWidth = this.pdRectangle.getWidth() - (2 * Setting.margin);

            if (group.logoUrl() != null && !group.logoUrl().isBlank()) {
                var imagePlace = new Place(Setting.margin * 2, yOffset, headerContentWidth - (2 * Setting.margin));
                var logoImg = loadImage(logoFolder(), group.logoUrl());
                if (logoImg != null) {
                    headerHeight += this.drawImage(canvas, logoImg, imagePlace, 60);
                } else {
                    headerHeight = Setting.margin / 2f;
                }
            } else {
                headerHeight = Setting.margin / 2f;
            }

            var institutePlace = new Place(Setting.margin, yOffset - headerHeight, headerContentWidth);
            headerHeight += drawParagraph(canvas, group.etablissement() != null ? group.etablissement() : "", institutePlace, TextAlign.CENTER, Setting.fontSize);

            var informationHeight = 0f;
            var typePlace = new Place(Setting.margin, yOffset - headerHeight - informationHeight, headerContentWidth);
            informationHeight += drawParagraph(canvas, evaluation.type() != null ? evaluation.type() : "", typePlace, TextAlign.CENTER, Setting.fontSize);

            var sectionPlace = new Place(Setting.margin, yOffset - headerHeight - informationHeight, headerContentWidth);
            informationHeight += drawParagraph(canvas, group.section() != null ? group.section() : "", sectionPlace, TextAlign.CENTER, Setting.fontSize);

            var designationPlace = new Place(Setting.margin, yOffset - headerHeight - informationHeight, headerContentWidth);
            informationHeight += drawParagraph(canvas, evaluation.designation() != null ? evaluation.designation() : "", designationPlace, TextAlign.CENTER, Setting.fontSize);

            var yearPlace = new Place(Setting.margin, yOffset - headerHeight - informationHeight, headerContentWidth);
            informationHeight += drawParagraph(canvas, group.year() != null ? group.year() : "", yearPlace, TextAlign.CENTER, Setting.fontSize);

            drawRectangle(canvas, Setting.margin, yOffset - headerHeight - (0.2f * Setting.lineSpacing), headerContentWidth, informationHeight);
            headerHeight += informationHeight;

            var groupPlace = new Place(Setting.margin, yOffset - headerHeight, headerContentWidth / 2);
            float hGroup = drawParagraph(canvas, "Groupe : " + Objects.requireNonNullElse(group.name(), ""), groupPlace, TextAlign.CENTER, Setting.fontSize);

            var durationPlace = new Place(Setting.margin + headerContentWidth / 2, yOffset - headerHeight, headerContentWidth / 2);
            int durationMin = evaluation.duration() != null ? (int) evaluation.duration().toMinutes() : 60;
            float hDuration = drawParagraph(canvas, "Durée : " + durationToString(durationMin), durationPlace, TextAlign.CENTER, Setting.fontSize);
            headerHeight += Math.max(hGroup, hDuration);

            var titlePlace = new Place(Setting.margin, yOffset - headerHeight, headerContentWidth);
            headerHeight += drawParagraph(canvas, "PV de Notes", titlePlace, TextAlign.CENTER, 16);

            return headerHeight;
        } catch (IOException e) {
            throw new FirstPageHeaderException(e);
        }
    }

    public void process() throws IOException {
        var canvas = addPageToTheDocument(false, false);
        try {
            float yOffset = pdRectangle.getHeight() - Setting.margin;
            final float width = pdRectangle.getWidth() - 2 * Setting.margin;
            yOffset -= drawFirstPageHeader(canvas) + 16;

            drawTableHeader(canvas, yOffset, width);
            yOffset -= 20;

            for (var student : studentDetailsList) {
                if (yOffset - 20 < Setting.margin) {
                    canvas.close();
                    canvas = addPageToTheDocument(false, false);
                    yOffset = pdRectangle.getHeight() - Setting.margin;
                    drawTableHeader(canvas, yOffset, width);
                    yOffset -= 20;
                }
                drawTableRow(canvas, yOffset, width, student);
                yOffset -= 20;
            }
        } finally {
            canvas.close();
        }
    }

    private void drawTableHeader(PDPageContentStream canvas, float yOffset, float width) throws IOException {
        float colWidth = width / TABLE_HEADERS.length;
        for (int i = 0; i < TABLE_HEADERS.length; i++) {
            float x = Setting.margin + i * colWidth;
            drawRectangle(canvas, x, yOffset, colWidth, 20);
            drawParagraph(canvas, TABLE_HEADERS[i], new Place(x, yOffset, colWidth), TextAlign.CENTER, Setting.fontSize);
        }
    }

    private void drawTableRow(PDPageContentStream canvas, float yOffset, float width, StudentDetails student) throws IOException {
        final float space = 5f;
        float colWidth = width / TABLE_HEADERS.length;

        String[] values = {
                Objects.requireNonNullElse(student.matriculation(), ""),
                Objects.requireNonNullElse(student.lastName(), ""),
                Objects.requireNonNullElse(student.firstName(), ""),
                String.format("%.2f", student.score()),
                ""
        };
        TextAlign[] aligns = {TextAlign.LEFT, TextAlign.LEFT, TextAlign.LEFT, TextAlign.CENTER, TextAlign.CENTER};

        for (int i = 0; i < values.length; i++) {
            float x = Setting.margin + i * colWidth;
            drawRectangle(canvas, x, yOffset, colWidth, 20);
            float textX = aligns[i] == TextAlign.LEFT ? x + space : x;
            float textWidth = aligns[i] == TextAlign.LEFT ? colWidth - 2 * space : colWidth;
            drawParagraph(canvas, values[i], new Place(textX, yOffset, textWidth), aligns[i], Setting.fontSize);
        }
    }
}
