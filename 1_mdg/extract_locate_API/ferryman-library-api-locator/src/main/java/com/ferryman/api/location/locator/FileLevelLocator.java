package com.ferryman.api.location.locator;

import com.ferryman.api.location.locator.file.InvolvedCodeFile;
import com.ferryman.api.location.locator.file.InvolvedCodeFileLocator;
import com.ferryman.common.entity.LibraryEntity;
import com.ferryman.maven.dependency.module.MavenProjectModel;

import java.util.List;
import java.util.Map;

public final class FileLevelLocator {
    public static FileLevelLocateResult locate(MavenProjectModel oldProjectModel, MavenProjectModel newProjectModel, String jdkVersion,
                                               List<LibraryEntity> originalLibraryList, List<LibraryEntity> targetLibraryList) {
        InvolvedCodeFileLocator involvedCodeFileLocator = new InvolvedCodeFileLocator(oldProjectModel, newProjectModel,
                jdkVersion, originalLibraryList, targetLibraryList);
        List<InvolvedCodeFile> involvedCodeFileList = involvedCodeFileLocator.locate();

        FileLevelLocateResult locateResult = new FileLevelLocateResult();
        locateResult.setInvolvedCodeFileList(involvedCodeFileList);

        List<String> libraryClassNameList = involvedCodeFileLocator.getLibraryClassNameList();
        locateResult.setLibraryClassNameList(libraryClassNameList);

        Map<String, List<String>> libraryClassNameMap = involvedCodeFileLocator.getLibraryClassNameMap();
        locateResult.setLibraryClassNameMap(libraryClassNameMap);

        locateResult.setTargetLibraryNode(involvedCodeFileLocator.getTargetDependencyNodeList());
        return locateResult;
    }
}
