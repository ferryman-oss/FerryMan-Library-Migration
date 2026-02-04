package com.ferryman.api.location.locator;

import com.ferryman.api.location.locator.file.InvolvedCodeFile;
import com.ferryman.maven.dependency.DependencyNode;
import lombok.Getter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Getter
public class FileLevelLocateResult {
    private List<InvolvedCodeFile> involvedCodeFileList;

    private List<String> libraryClassNameList; // list of all library class name

    private Map<String, List<String>> libraryClassNameMap; // library signature ---> the list of class name in this library

    private List<DependencyNode> targetLibraryNodeList;

    public void setInvolvedCodeFileList(List<InvolvedCodeFile> involvedCodeFileList) {
        if (involvedCodeFileList == null) involvedCodeFileList = new ArrayList<>();
        this.involvedCodeFileList = involvedCodeFileList;
    }

    public void setLibraryClassNameList(List<String> libraryClassNameList) {
        if (libraryClassNameList == null) libraryClassNameList = new ArrayList<>();
        this.libraryClassNameList = libraryClassNameList;
    }

    public void setLibraryClassNameMap(Map<String, List<String>> libraryClassNameMap) {
        if (libraryClassNameMap == null) libraryClassNameMap = new HashMap<>();
        this.libraryClassNameMap = libraryClassNameMap;
    }

    public void setTargetLibraryNode(List<DependencyNode> targetLibraryNodeList) {
        if (targetLibraryNodeList == null) targetLibraryNodeList = new ArrayList<>();
        this.targetLibraryNodeList = targetLibraryNodeList;
    }
}
