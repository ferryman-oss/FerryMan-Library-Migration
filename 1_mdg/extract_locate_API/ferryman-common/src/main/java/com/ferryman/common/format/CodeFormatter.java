package com.ferryman.common.format;

import lombok.extern.slf4j.Slf4j;
import org.eclipse.jdt.core.ToolFactory;
import org.eclipse.jdt.core.formatter.DefaultCodeFormatterConstants;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.text.edits.TextEdit;

import java.util.Map;

@Slf4j
public class CodeFormatter {
    public String methodCode;

    public CodeFormatter(String methodCode) {
        this.methodCode = methodCode;
    }

    public String startFormat() {
        try {
            Map<String, String> options = DefaultCodeFormatterConstants.getEclipseDefaultSettings();
            options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_FORMAT_JAVADOC_COMMENT, DefaultCodeFormatterConstants.FALSE);
            options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_FORMAT_BLOCK_COMMENT, DefaultCodeFormatterConstants.FALSE);
            options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_FORMAT_LINE_COMMENT, DefaultCodeFormatterConstants.FALSE);
            options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_FORMAT_SOURCE, DefaultCodeFormatterConstants.FALSE);
            options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_CLEAR_BLANK_LINES_IN_BLOCK_COMMENT, DefaultCodeFormatterConstants.FALSE);
            options.put(DefaultCodeFormatterConstants.FORMATTER_COMMENT_CLEAR_BLANK_LINES_IN_JAVADOC_COMMENT, DefaultCodeFormatterConstants.FALSE);

            org.eclipse.jdt.core.formatter.CodeFormatter formatter = ToolFactory.createCodeFormatter(options);
            TextEdit edit = formatter.format(
                    org.eclipse.jdt.core.formatter.CodeFormatter.K_COMPILATION_UNIT,
                    methodCode,
                    0,
                    methodCode.length(),
                    0,
                    System.lineSeparator());

            if (edit != null) {
                IDocument doc = new Document(methodCode);
                edit.apply(doc);
                return doc.get();
            }
        } catch (Exception e) {
            log.error("FormatCodeError: ", e);
        }
        log.warn("MethodCodeFormatterReturnNull");
        return this.methodCode;
    }
}
