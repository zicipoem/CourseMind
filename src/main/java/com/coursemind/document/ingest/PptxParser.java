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
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.springframework.stereotype.Component;

/**
 * PPTX 解析器：逐张幻灯片提取文本，幻灯片号从 1 开始。
 * <p>图片型幻灯片提取不到文本，会在空内容时给出提示。</p>
 */
@Component
public class PptxParser implements DocumentParser {

    @Override
    public boolean supports(String ext) {
        return "pptx".equals(ext);
    }

    @Override
    public ParsedDocument parse(Path file) {
        List<ParsedUnit> units = new ArrayList<>();
        try (InputStream in = Files.newInputStream(file);
             XMLSlideShow slideShow = new XMLSlideShow(in)) {
            int slideNo = 0;
            for (XSLFSlide slide : slideShow.getSlides()) {
                slideNo++;
                StringBuilder sb = new StringBuilder();
                for (XSLFShape shape : slide.getShapes()) {
                    appendShape(shape, sb);
                }
                String text = TextCleaner.normalize(sb.toString());
                if (!text.isBlank()) {
                    units.add(new ParsedUnit(Locator.slide(slideNo), text));
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "PPTX 解析失败: " + e.getMessage(), e);
        }
        if (units.isEmpty()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY,
                    "PPTX 未提取到文本", "可能是图片型幻灯片，暂不支持 OCR");
        }
        return new ParsedDocument(units);
    }

    private void appendShape(XSLFShape shape, StringBuilder sb) {
        if (shape instanceof XSLFTextShape textShape) {
            appendLine(sb, textShape.getText());
        } else if (shape instanceof XSLFTable table) {
            for (XSLFTableRow row : table.getRows()) {
                List<String> cells = new ArrayList<>();
                for (XSLFTableCell cell : row.getCells()) {
                    cells.add(cell.getText());
                }
                appendLine(sb, String.join(" | ", cells));
            }
        } else if (shape instanceof XSLFGroupShape group) {
            for (XSLFShape child : group.getShapes()) {
                appendShape(child, sb);
            }
        }
    }

    private void appendLine(StringBuilder sb, String text) {
        if (text != null && !text.isBlank()) {
            sb.append(text.strip()).append('\n');
        }
    }
}
