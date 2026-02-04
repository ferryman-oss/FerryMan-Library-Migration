package com.ferryman.code.qualify;

import cn.hutool.core.io.FileUtil;

import java.io.File;
import java.util.List;

public class ProjectCodeQualifyResolver {
    private File projectDir;
    private File outputDir;
    private List<String> qualifiedNameList;

    public ProjectCodeQualifyResolver(File projectDir, File outputDir, List<String> qualifiedNameList) {
        if (!FileUtil.exist(projectDir)) {
            throw new RuntimeException("");
        }
        this.projectDir = projectDir;
        this.outputDir = outputDir;
        this.qualifiedNameList = qualifiedNameList;
    }

    public File qualifyProjectCode() {
        FileUtil.mkdir(outputDir);


        return outputDir;
    }

}
