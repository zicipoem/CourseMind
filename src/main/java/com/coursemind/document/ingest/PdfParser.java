package com.coursemind.document.ingest;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.vector.Locator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * PDF 解析器：逐页提取文本，页码从 1 开始。
 */
@Component
public class PdfParser implements DocumentParser {

    @Override
    public boolean supports(String ext) {
        return "pdf".equals(ext);
    }

    @Override
    public ParsedDocument parse(Path file) {
        List<ParsedUnit> units = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = TextCleaner.normalize(stripper.getText(document));
                if (!text.isBlank()) {
                    units.add(new ParsedUnit(Locator.page(page), text));
                }
            }
        } catch (InvalidPasswordException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "PDF 已加密，无法解析");
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "PDF 解析失败: " + e.getMessage(), e);
        }
        if (units.isEmpty()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY,
                    "PDF 未提取到文本", "可能是扫描件，暂不支持 OCR");
        }
        return new ParsedDocument(units);
    }
}
