package com.ferryman.api.location.locator.file;

import lombok.Getter;
import lombok.Setter;

import java.io.File;
import java.util.Objects;

@Getter
@Setter
public class InvolvedCodeFile {
    private String codeFilePath;

    private File codeFile;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        InvolvedCodeFile that = (InvolvedCodeFile) o;
        return Objects.equals(codeFilePath, that.codeFilePath) && Objects.equals(codeFile, that.codeFile);
    }

    @Override
    public int hashCode() {
        return Objects.hash(codeFilePath, codeFile);
    }
}
