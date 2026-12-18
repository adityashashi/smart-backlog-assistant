package com.smartbacklog.input;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartbacklog.TestData;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class DocumentReaderTest {

    private final DocumentReader reader = reader(5_000_000, 150_000);

    @Test
    void readsMarkdownAndNormalizes() {
        var doc =
                reader.read("Notes.MD", ("﻿" + TestData.DOCUMENT_TEXT.replace("\n", "\r\n") + "\n\n").getBytes(UTF_8));

        assertThat(doc)
                .isEqualTo(new SourceDocument("Notes.MD", DocumentFormat.MARKDOWN, TestData.DOCUMENT_TEXT, null));
    }

    @Test
    void readsMarkdownLongExtensionAndText() {
        assertThat(reader.read("a.markdown", "# A".getBytes(UTF_8)).format()).isEqualTo(DocumentFormat.MARKDOWN);
        assertThat(reader.read("a.txt", "A".getBytes(UTF_8)).format()).isEqualTo(DocumentFormat.TEXT);
    }

    @Test
    void readsPastedText() {
        assertThat(reader.readText("  Users want CSV export.  \r\n"))
                .isEqualTo(new SourceDocument("pasted-text", DocumentFormat.TEXT, "Users want CSV export.", null));
    }

    @Test
    void rejectsOtherExtensions() {
        assertProblem(() -> reader.read("spec.docx", "PK".getBytes(UTF_8)), ProblemType.UNSUPPORTED_FILE_TYPE);
        assertProblem(() -> reader.read("README", "A".getBytes(UTF_8)), ProblemType.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void rejectsPdfWithoutMagic() {
        assertProblem(() -> reader.read("a.pdf", "plain text".getBytes(UTF_8)), ProblemType.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void rejectsTextFileThatIsAPdf() {
        assertProblem(() -> reader.read("a.txt", "%PDF-1.7 ...".getBytes(UTF_8)), ProblemType.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void rejectsInvalidUtf8AndNulBytes() {
        assertProblem(
                () -> reader.read("a.txt", new byte[] {'a', (byte) 0xC3, 'b'}), ProblemType.UNSUPPORTED_FILE_TYPE);
        assertProblem(() -> reader.read("a.md", new byte[] {'a', 0, 'b'}), ProblemType.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void rejectsZeroByteFilesAndBlankText() {
        assertProblem(() -> reader.read("a.txt", new byte[0]), ProblemType.EMPTY_DOCUMENT);
        assertProblem(() -> reader.read("a.pdf", new byte[0]), ProblemType.EMPTY_DOCUMENT);
        assertProblem(() -> reader.read("a.md", " \r\n\t\n ".getBytes(UTF_8)), ProblemType.EMPTY_DOCUMENT);
        assertProblem(() -> reader.readText("   "), ProblemType.EMPTY_DOCUMENT);
    }

    @Test
    void rejectsTextOverTheCharLimitNamingBothNumbers() {
        var small = reader(5_000_000, 1_000);
        var text = "x".repeat(1_001);

        assertThatThrownBy(() -> small.read("a.txt", text.getBytes(UTF_8)))
                .isInstanceOfSatisfying(AppException.class, e -> {
                    assertThat(e.type()).isEqualTo(ProblemType.INPUT_TOO_LARGE);
                    assertThat(e.detail()).contains("1,001").contains("1,000").doesNotContain("xxx");
                });
        assertProblem(() -> small.readText(text), ProblemType.INPUT_TOO_LARGE);
        assertThat(small.readText("x".repeat(1_000)).text()).hasSize(1_000);
    }

    @Test
    void rejectsFilesOverTheByteLimitNamingBothNumbers() {
        assertThatThrownBy(() -> reader(100, 150_000).read("a.txt", new byte[101]))
                .isInstanceOfSatisfying(AppException.class, e -> {
                    assertThat(e.type()).isEqualTo(ProblemType.INPUT_TOO_LARGE);
                    assertThat(e.detail()).contains("101").contains("100");
                });
    }

    @Test
    void extractsTextFromEveryPdfPage() throws IOException {
        var doc = reader.read("prd.pdf", pdf("First page requirement.", "Second page requirement."));

        assertThat(doc.format()).isEqualTo(DocumentFormat.PDF);
        assertThat(doc.pages()).isEqualTo(2);
        assertThat(doc.text()).contains("First page requirement.").contains("Second page requirement.");
    }

    @Test
    void blankPagePdfIsUnreadable() throws IOException {
        var scan = pdf("");

        assertProblem(() -> reader.read("scan.pdf", scan), ProblemType.UNREADABLE_PDF);
    }

    @Test
    void corruptPdfIsUnreadable() {
        var bytes = new byte[512];
        new Random(42).nextBytes(bytes);
        System.arraycopy("%PDF-".getBytes(UTF_8), 0, bytes, 0, 5);

        assertProblem(() -> reader.read("broken.pdf", bytes), ProblemType.UNREADABLE_PDF);
    }

    @Test
    void encryptedPdfIsUnreadableAndSaysSo() throws IOException {
        // A user password makes PDFBox throw on load; an owner password alone loads but reports isEncrypted().
        for (var userPassword : new String[] {"secret", ""}) {
            var bytes = encrypted(pdf("Hidden requirement."), userPassword);

            assertThatThrownBy(() -> reader.read("locked.pdf", bytes)).isInstanceOfSatisfying(AppException.class, e -> {
                assertThat(e.type()).isEqualTo(ProblemType.UNREADABLE_PDF);
                assertThat(e.detail()).contains("encrypted");
            });
        }
    }

    @Test
    void pdfOverThePageCapIsTooLargeBeforeExtraction() throws IOException {
        var pages = new String[DocumentReader.MAX_PDF_PAGES + 1];
        Arrays.fill(pages, "");

        assertThatThrownBy(() -> reader.read("huge.pdf", pdf(pages))).isInstanceOfSatisfying(AppException.class, e -> {
            assertThat(e.type()).isEqualTo(ProblemType.INPUT_TOO_LARGE);
            assertThat(e.detail()).contains("501").contains("500");
        });
    }

    @Test
    void safeNameReplacesUnsafeCharactersAndCapsTheLength() {
        assertThat(SourceDocument.safeName("../notes\n\r<x>.md")).isEqualTo(".._notes___x_.md");
        assertThat(SourceDocument.safeName("a".repeat(150))).hasSize(100);
    }

    static DocumentReader reader(long maxFileBytes, int maxDocumentChars) {
        return new DocumentReader(new AppProperties(
                null,
                new AppProperties.Limits(
                        DataSize.ofBytes(maxFileBytes), DataSize.ofMegabytes(1), maxDocumentChars, 200),
                ""));
    }

    /** One page per argument; an empty string gives a page with no text, like a scan. */
    private static byte[] pdf(String... pages) throws IOException {
        try (var doc = new PDDocument()) {
            for (var text : pages) {
                var page = new PDPage();
                doc.addPage(page);
                if (text.isEmpty()) {
                    continue;
                }
                try (var content = new PDPageContentStream(doc, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(text);
                    content.endText();
                }
            }
            var out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] encrypted(byte[] pdf, String userPassword) throws IOException {
        try (var doc = Loader.loadPDF(pdf)) {
            doc.protect(new StandardProtectionPolicy("owner", userPassword, new AccessPermission()));
            var out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static void assertProblem(Runnable call, ProblemType type) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        AppException.class, e -> assertThat(e.type()).isEqualTo(type));
    }
}
