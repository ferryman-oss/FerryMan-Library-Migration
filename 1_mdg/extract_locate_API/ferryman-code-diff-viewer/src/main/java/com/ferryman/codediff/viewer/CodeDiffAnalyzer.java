package com.ferryman.codediff.viewer;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.algorithm.DiffException;
import com.github.difflib.patch.Patch;

import java.util.Arrays;
import java.util.List;

public class CodeDiffAnalyzer {

    private static final String LABEL = "Diff";

    private static final Integer CONTEXT_SIZE = 10;

    private final String previousCode;

    private final String posteriorCode;

    private final String label;

    public CodeDiffAnalyzer(String previousCode, String posteriorCode, String label) {
        if (previousCode == null) {
            previousCode = "";
        }

        if (posteriorCode == null) {
            posteriorCode = "";
        }

        if (label == null) {
            label = LABEL;
        }
        this.label = label;
        this.previousCode = previousCode;
        this.posteriorCode = posteriorCode;
    }

    public String getDiffString() throws DiffException {
        List<String> originalLines = Arrays.stream(previousCode.split("\n")).toList();
        Patch<String> patch = DiffUtils.diff(previousCode, posteriorCode, null);
        List<String> diffStringList = UnifiedDiffUtils.generateUnifiedDiff(label, label, originalLines, patch, CONTEXT_SIZE);
        return String.join("\n", diffStringList);
    }
}
