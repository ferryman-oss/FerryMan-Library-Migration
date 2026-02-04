package com.ferryman.codediff.viewer;

import lombok.Getter;

@Getter
public class CodeFileDiff {
    private final String codeFilePath;
    private final String previousCode;
    private final String posteriorCode;

    public CodeFileDiff(String codeFilePath, String previousCode, String posteriorCode) {
        this.codeFilePath = codeFilePath;
        this.previousCode = previousCode;
        this.posteriorCode = posteriorCode;
    }
}
