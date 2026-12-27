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
import org.apache.poi.hslf.usermodel.HSLFSlide;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hslf.usermodel.HSLFTable;
import org.apache.poi.hslf.usermodel.HSLFTableCell;
import org.apache.poi.hslf.usermodel.HSLFTextShape;
import org.apache.poi.sl.usermodel.Shape;
import org.springframework.stereotype.Component;

/**
 * PPT（老二进制格式）解析器：尽力提取文本框与表格内容。
 */
@Component
public class PptParser implements DocumentParser {

    @Override
    public boolean supports(String ext) {
        return "ppt".equals(ext);
    }

    @Override
    public ParsedDocument parse(Path file) {
        List<ParsedUnit> units = new ArrayList<>();
        try (InputStream in = Files.newInputStream(file);
             HSLFSlideShow slideShow = new HSLFSlideShow(in)) {
            int slideNo = 0;
            for (HSLFSlide slide : slideShow.getSlides()) {
                slideNo++;
                StringBuilder sb = new StringBuilder();
                for (Shape<?, ?> shape : slide.getShapes()) {
                    if (shape instanceof HSLFTextShape textShape) {
                        appendLine(sb, textShape.getText());
                    } else if (shape instanceof HSLFTable table) {
                        appendTable(table, sb);
                    }
                }
                String text = TextCleaner.normalize(sb.toString());
                if (!text.isBlank()) {
                    units.add(new ParsedUnit(Locator.slide(slideNo), text));
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "PPT 解析失败: " + e.getMessage(), e);
        }
        if (units.isEmpty()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY,
                    "PPT 未提取到文本", "可能是图片型幻灯片或版式过于复杂");
        }
        return new ParsedDocument(units);
    }

    private void appendTable(HSLFTable table, StringBuilder sb) {
        for (int r = 0; r < table.getNumberOfRows(); r++) {
            List<String> cells = new ArrayList<>();
            for (int c = 0; c < table.getNumberOfColumns(); c++) {
                HSLFTableCell cell = table.getCell(r, c);
                cells.add(cell == null ? "" : cell.getText());
            }
            appendLine(sb, String.join(" | ", cells));
        }
    }

    private void appendLine(StringBuilder sb, String text) {
        if (text != null && !text.isBlank()) {
            sb.append(text.strip()).append('\n');
        }
    }
}
