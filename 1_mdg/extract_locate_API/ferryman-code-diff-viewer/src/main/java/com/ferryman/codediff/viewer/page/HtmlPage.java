package com.ferryman.codediff.viewer.page;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class HtmlPage {
    private List<ModifiedCodeFile> modifiedCodeFileList;
}
