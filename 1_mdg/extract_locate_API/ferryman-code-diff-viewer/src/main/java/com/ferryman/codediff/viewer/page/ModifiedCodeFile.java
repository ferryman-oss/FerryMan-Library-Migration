package com.ferryman.codediff.viewer.page;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ModifiedCodeFile {
    private String codeFilePath;
    private String codeDiffStr;
}
