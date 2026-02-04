package com.ferryman.common.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CodeUtil {
    public static String removeJavaDoc(String sourceCode) {
        final Pattern JAVADOC = Pattern.compile(
                "/\\*\\*[\\s\\S]*?\\*/",
                Pattern.DOTALL
        );

        Matcher m = JAVADOC.matcher(sourceCode);
        return m.replaceAll("");
    }

    public static Integer countLOC(File codeFile) {
        Integer count = 0;
        try (BufferedReader br = Files.newBufferedReader(codeFile.toPath(), StandardCharsets.UTF_8)) {
            while (br.readLine() != null) {
                count++;
            }
        } catch (IOException ignored) {
        }
        return count;
    }
}
