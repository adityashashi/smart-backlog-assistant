package com.smartbacklog.input;

import static com.smartbacklog.model.ProblemType.EMPTY_DOCUMENT;
import static com.smartbacklog.model.ProblemType.INPUT_TOO_LARGE;
import static com.smartbacklog.model.ProblemType.UNREADABLE_PDF;
import static com.smartbacklog.model.ProblemType.UNSUPPORTED_FILE_TYPE;

import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/** Type detection, UTF-8 decoding, PDF extraction, normalization and size limits (SDD §6.1–§6.3). */
@Component
public class DocumentReader {

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final String SCANNED = "No text could be extracted from %s (%d pages). Scanned PDFs are not"
            + " supported; export the document as text or a text-based PDF.";
    private static final String ENCRYPTED = "The PDF is encrypted or password-protected; remove the protection first.";
    /*
     * A file under max-file-bytes can still declare thousands of pages or huge streams. 500 pages is far more than
     * max-document-chars of prose, so a real document never hits it, while extraction time stays bounded.
     */
    static final int MAX_PDF_PAGES = 500;
    // PDFBox's default scratch cache is unbounded heap; with this cap a hostile file fails as unreadable instead.
    private static final long MAX_PDF_SCRATCH_BYTES = 64L * 1024 * 1024;

    private final AppProperties props;

    public DocumentReader(AppProperties props) {
        this.props = props;
    }

    /** An uploaded or CLI file; {@code name} is the original file name. */
    public SourceDocument read(String name, byte[] bytes) {
        long maxBytes = props.limits().maxFileBytes().toBytes();
        if (bytes.length > maxBytes) {
            throw tooLarge("Document file is %,d bytes; the limit is %,d.", bytes.length, maxBytes);
        }
        var format = formatOf(name);
        if (bytes.length == 0) {
            throw new AppException(EMPTY_DOCUMENT, "The document file is empty (0 bytes).");
        }
        // The extension alone is not trusted: a renamed file would reach the wrong decoder.
        boolean pdfMagic =
                Arrays.equals(bytes, 0, Math.min(bytes.length, PDF_MAGIC.length), PDF_MAGIC, 0, PDF_MAGIC.length);
        if (pdfMagic != (format == DocumentFormat.PDF)) {
            throw new AppException(UNSUPPORTED_FILE_TYPE, "The file content does not match its extension.");
        }
        if (format == DocumentFormat.PDF) {
            return readPdf(name, bytes);
        }
        var text = checked(decodeUtf8(bytes), EMPTY_DOCUMENT, "The document has no text.");
        return new SourceDocument(name, format, text, null);
    }

    /** Pasted text: format {@code TEXT}, name {@code pasted-text}. */
    public SourceDocument readText(String text) {
        var normalized = checked(text, EMPTY_DOCUMENT, "The pasted text is blank.");
        return new SourceDocument("pasted-text", DocumentFormat.TEXT, normalized, null);
    }

    private static DocumentFormat formatOf(String name) {
        var lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) return DocumentFormat.PDF;
        if (lower.endsWith(".md") || lower.endsWith(".markdown")) return DocumentFormat.MARKDOWN;
        if (lower.endsWith(".txt")) return DocumentFormat.TEXT;
        throw new AppException(UNSUPPORTED_FILE_TYPE, "Only .md, .markdown, .txt and .pdf files are supported.");
    }

    private static String decodeUtf8(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new AppException(UNSUPPORTED_FILE_TYPE, "The file is not valid UTF-8 text.");
        }
        // Checked before normalization, which would silently drop it: a NUL byte means binary, not text.
        if (text.indexOf('\0') >= 0) {
            throw new AppException(UNSUPPORTED_FILE_TYPE, "The file contains NUL bytes, so it is not text.");
        }
        return text;
    }

    // PDFBox runs locally (D-14): one text path for all formats, and quotes are verified against what we extracted.
    private SourceDocument readPdf(String name, byte[] bytes) {
        var scratch = MemoryUsageSetting.setupMainMemoryOnly(MAX_PDF_SCRATCH_BYTES).streamCache;
        try (var doc = Loader.loadPDF(new RandomAccessReadBuffer(bytes), scratch)) {
            if (doc.isEncrypted()) throw new AppException(UNREADABLE_PDF, ENCRYPTED);
            int pages = doc.getNumberOfPages();
            if (pages > MAX_PDF_PAGES) throw tooLarge("The PDF has %,d pages; the limit is %,d.", pages, MAX_PDF_PAGES);
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            var text = checked(stripper.getText(doc), UNREADABLE_PDF, SCANNED.formatted(name, pages));
            return new SourceDocument(name, DocumentFormat.PDF, text, pages);
        } catch (InvalidPasswordException e) {
            // Thrown for a user password, before isEncrypted() can be asked; same answer either way.
            throw new AppException(UNREADABLE_PDF, ENCRYPTED);
        } catch (IOException e) {
            throw new AppException(UNREADABLE_PDF, "The PDF could not be parsed.");
        }
    }

    /** Normalizes, then rejects blank or over-limit text; never truncates (SDD §4.4). */
    private String checked(String raw, ProblemType ifBlank, String blankDetail) {
        var text = TextNormalizer.forModel(raw);
        if (text.isEmpty()) throw new AppException(ifBlank, blankDetail);
        int max = props.limits().maxDocumentChars();
        if (text.length() > max) {
            throw tooLarge(
                    "Document text is %,d characters; the limit is %,d. Split the document and analyse each part.",
                    text.length(), max);
        }
        return text;
    }

    /** Locale-independent digit grouping, so the detail reads the same on every server. */
    static AppException tooLarge(String template, Object... numbers) {
        return new AppException(INPUT_TOO_LARGE, String.format(Locale.ROOT, template, numbers));
    }
}
