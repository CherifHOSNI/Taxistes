package tn.taxistes.evidence;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentCatalog;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

/**
 * Rewrites a PDF without its metadata (author, software, XMP), its scripts and its attached files.
 * Encrypted PDFs are refused: neither moderators nor verified profiles could open them.
 */
final class PdfCleaner {

	static final class InvalidPdf extends Exception {

		InvalidPdf(String message, Throwable cause) {
			super(message, cause);
		}
	}

	private PdfCleaner() {
	}

	static boolean detect(byte[] head) {
		return head.length >= 5 && head[0] == '%' && head[1] == 'P' && head[2] == 'D' && head[3] == 'F'
				&& head[4] == '-';
	}

	static void clean(Path in, Path out) throws InvalidPdf, IOException {
		try (PDDocument doc = load(in)) {
			if (doc.isEncrypted()) {
				throw new InvalidPdf("Encrypted PDF", null);
			}
			if (doc.getNumberOfPages() == 0) {
				throw new InvalidPdf("PDF without pages", null);
			}
			doc.setDocumentInformation(new PDDocumentInformation());
			PDDocumentCatalog catalog = doc.getDocumentCatalog();
			COSDictionary root = catalog.getCOSObject();
			root.removeItem(COSName.METADATA);
			root.removeItem(COSName.OPEN_ACTION);
			root.removeItem(COSName.AA);
			if (root.getCOSDictionary(COSName.NAMES) instanceof COSDictionary names) {
				names.removeItem(COSName.JAVA_SCRIPT);
				names.removeItem(COSName.EMBEDDED_FILES);
			}
			doc.getDocument().getTrailer().removeItem(COSName.ID);
			doc.save(out.toFile());
		}
	}

	private static PDDocument load(Path in) throws InvalidPdf {
		try {
			return Loader.loadPDF(in.toFile());
		}
		catch (IOException e) { // includes InvalidPasswordException
			throw new InvalidPdf("Unreadable PDF", e);
		}
	}
}
