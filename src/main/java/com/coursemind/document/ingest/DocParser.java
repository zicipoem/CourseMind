package com.coursemind.document.ingest;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.vector.Locator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.springframework.stereotype.Component;

/**
 * DOC（老二进制格式）解析器：按段落提取文本，忠实度有限，属于尽力解析。
 */
@Component
public class DocParser implements DocumentParser {

    @Override
    public boolean supports(String ext) {
        return "doc".equals(ext);
    }

    @Override
    public ParsedDocument parse(Path file) {
        List<ParsedUnit> units = new ArrayList<>();
        try (InputStream in = Files.newInputStream(file);
             HWPFDocument document = new HWPFDocument(in)) {
            WordExtractor extractor = new WordExtractor(document);
            int paragraphNo = 0;
            for (String raw : extractor.getParagraphText()) {
                String text = TextCleaner.normalize(raw);
                if (!text.isBlank()) {
                    paragraphNo++;
                    units.add(new ParsedUnit(Locator.paragraph(paragraphNo, paragraphNo), text));
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "DOC 解析失败: " + e.getMessage(), e);
        }
        if (units.isEmpty()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY, "DOC 未提取到文本");
        }
        return new ParsedDocument(units);
    }
}
