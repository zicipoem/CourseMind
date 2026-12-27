package com.coursemind.document.ingest;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import com.coursemind.vector.Locator;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * TXT / Markdown 解析器：按空行切段，段号从 1 开始。
 */
@Component
public class TextParser implements DocumentParser {

    private static final Charset GB18030 = Charset.forName("GB18030");

    @Override
    public boolean supports(String ext) {
        return "txt".equals(ext) || "md".equals(ext);
    }

    @Override
    public ParsedDocument parse(Path file) {
        String raw;
        try {
            raw = decode(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.DOCUMENT_PARSE_FAILED, "读取文件失败: " + file.getFileName(), e);
        }
        String text = TextCleaner.normalize(raw);
        if (text.isBlank()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY, "文件内容为空");
        }

        List<ParsedUnit> units = new ArrayList<>();
        int paragraphNo = 0;
        for (String block : text.split("\n{2,}")) {
            String trimmed = block.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            paragraphNo++;
            units.add(new ParsedUnit(Locator.paragraph(paragraphNo, paragraphNo), trimmed));
        }
        if (units.isEmpty()) {
            throw new BusinessException(ErrorCode.DOCUMENT_EMPTY, "未提取到有效文本");
        }
        return new ParsedDocument(units);
    }

    /**
     * 优先按 UTF-8 严格解码，失败时回退 GB18030（中文课件常见编码）。
     */
    private String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, GB18030);
        }
    }
}
