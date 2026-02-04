package com.ferryman.api.location.locator.api;

import cn.hutool.core.io.FileUtil;
import com.ferryman.jdt.compilation.analyzer.JDTProjectCodeAnalyzer;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;
import com.ferryman.maven.dependency.DependencyNode;
import com.ferryman.maven.dependency.module.MavenProjectModel;
import lombok.Getter;

import java.io.File;
import java.util.*;

@Getter
public class ApiCallSiteLocator {
    private final MavenProjectModel oldProjectModel;
    private final List<File> sourceFileList;
    private final Map<String, List<String>> libraryClassNameMap;
    private final JDKVersionEnum jdkVersionEnum;
    private List<PerFileApiCallSiteLocateResult> fileApiCallSiteLocateResultList;

    public ApiCallSiteLocator(MavenProjectModel oldProjectModel, String jdkVersion, List<File> sourceFileList, Map<String, List<String>> libraryClassNameMap) {
        this.oldProjectModel = oldProjectModel;
        this.sourceFileList = sourceFileList;
        this.libraryClassNameMap = libraryClassNameMap;
        this.jdkVersionEnum = JDKVersionEnum.getJDKVersion(jdkVersion);
    }

    public List<PerFileApiCallSiteLocateResult> locate() {
        if (this.fileApiCallSiteLocateResultList == null) {
            // get all the line number of the statement that contains the api call site
            List<String> dependencyJarList = new ArrayList<>(oldProjectModel.getClasspathList());

            // get all dependency
            List<DependencyNode> allDependencyNodes = oldProjectModel.getAllDependencyNodes();
            for (DependencyNode node : allDependencyNodes) {
                if (FileUtil.exist(node.getJarFile())) {
                    dependencyJarList.add(node.getJarFile().getAbsolutePath());
                }
            }

            ApiCallSiteRequester apiRequester = new ApiCallSiteRequester(libraryClassNameMap);

            String[] sourcePathArray = sourceFileList.stream().map(File::getAbsolutePath).toList().toArray(new String[0]);

            JDTProjectCodeAnalyzer jdtProjectCodeAnalyzer = new JDTProjectCodeAnalyzer(sourcePathArray, dependencyJarList, null,
                    jdkVersionEnum, apiRequester);
            jdtProjectCodeAnalyzer.acceptCompilationUnits();

            Map<String, Set<Integer>> callSiteLineNumberMap = apiRequester.getCallSiteLineNumberMap();
            Map<String, Set<Integer>> importStatementLineNumberMap = apiRequester.getImportStatementLineNumberMap();
            Map<String, List<ApiCallSitePoint>> apiCallSitePointMap = apiRequester.getApiCallSitePointMap();

            this.fileApiCallSiteLocateResultList = new ArrayList<>();
            Set<String> filePathSet = callSiteLineNumberMap.keySet();
            for (String filePath : filePathSet) {
                Set<Integer> callSiteLineNumberSet = callSiteLineNumberMap.getOrDefault(filePath, new TreeSet<>());
                Set<Integer> importStatementLineNumberSet = importStatementLineNumberMap.getOrDefault(filePath, new TreeSet<>());
                List<ApiCallSitePoint> apiCallSitePointList = apiCallSitePointMap.getOrDefault(filePath, new ArrayList<>());
                PerFileApiCallSiteLocateResult fileApiCallSiteLocateResult = new PerFileApiCallSiteLocateResult(filePath,
                        importStatementLineNumberSet, callSiteLineNumberSet, apiCallSitePointList);
                this.fileApiCallSiteLocateResultList.add(fileApiCallSiteLocateResult);
            }
        }
        return this.fileApiCallSiteLocateResultList;
    }
}
