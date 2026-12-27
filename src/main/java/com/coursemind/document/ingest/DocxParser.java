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
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

/**
 * DOCX 解析器：按正文顺序提取段落与表格行，段落号从 1 开始。
 */
@Component
public class DocxParser implements DocumentParser {

    @Override
    public boolean supports(String ext) {
        return "docx".equals(ext);
    }

    @Override
    public ParsedDocument parse(Path file) {
        List<ParsedUnit> units = new ArrayList<>();
        try (InputStream in = Files.newInputStream(file);
             XWPFDocument document = new XWPFDocument(in)) {
            int paragraphNo = 0;
            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String text = TextCleaner.normalize(paragraph.getText());
                    if (!text.isBlank()) {
                        paragraphNo++;
                        units.add(new ParsedUnit(Locator.paragraph(paragraphNo, paragraphNo), text));
                    }
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = new ArrayList<>();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            cells.add(cell.getText());
                        }
                        String text = TextCleaner.normalize(String.join(" | ", cells));
                        if (!text.isBlank()) {
                            paragraphNo++;
                            units.add(new ParsedUnit(Locator.paragraph(paragraphNo, paragraphNo), text));
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "DOCX 解析失败: " + e.getMessage(), e);
        }
        if (units.isEmpty()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY, "DOCX 未提取到文本");
        }
        return new ParsedDocument(units);
    }
}
