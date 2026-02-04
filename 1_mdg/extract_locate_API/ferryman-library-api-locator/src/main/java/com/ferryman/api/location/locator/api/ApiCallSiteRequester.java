package com.ferryman.api.location.locator.api;

import com.ferryman.api.location.locator.api.visitor.LocateApiCallSitePointVisitor;
import com.ferryman.api.location.locator.file.InvolvedCodeFile;
import com.ferryman.jdt.compilation.analyzer.AnalysisRequester;
import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class ApiCallSiteRequester extends AnalysisRequester {
    private final List<InvolvedCodeFile> involvedCodeFileList = new CopyOnWriteArrayList<>();
    private final Map<String, CompilationUnit> compilationUnitMap = new ConcurrentHashMap<>();
    private final Map<String, List<String>> libraryClassNameMap;
    private final Map<String, Set<Integer>> callSiteLineNumberMap = new ConcurrentHashMap<>();
    private final Map<String, Set<Integer>> importStatementLineNumberMap = new ConcurrentHashMap<>();
    private final Map<String, List<ApiCallSitePoint>> apiCallSitePointMap = new ConcurrentHashMap<>();

    public ApiCallSiteRequester(Map<String, List<String>> libraryClassNameMap) {
        this.libraryClassNameMap = libraryClassNameMap;
    }

    @Override
    public synchronized void accept(File codeFile, CompilationUnit ast) {
        compilationUnitMap.put(codeFile.getAbsolutePath(), ast);
        LocateApiCallSitePointVisitor locateApiCallSitePointVisitor = new LocateApiCallSitePointVisitor(ast, libraryClassNameMap);
        ast.accept(locateApiCallSitePointVisitor);
        Set<Integer> callSiteLineNumberList = locateApiCallSitePointVisitor.getCallSiteLineNumberSet();
        callSiteLineNumberMap.put(codeFile.getAbsolutePath(), callSiteLineNumberList);

        Set<Integer> importStatementLineNumberSet = locateApiCallSitePointVisitor.getImportStatementLineNumberSet();
        importStatementLineNumberMap.put(codeFile.getAbsolutePath(), importStatementLineNumberSet);

        List<ApiCallSitePoint> apiCallSitePointList = locateApiCallSitePointVisitor.getApiCallSitePointList();
        apiCallSitePointMap.put(codeFile.getAbsolutePath(), apiCallSitePointList);
    }

    public List<InvolvedCodeFile> getInvolvedCodeFileList() {
        return involvedCodeFileList;
    }

    public Map<String, CompilationUnit> getCompilationUnitMap() {
        return compilationUnitMap;
    }

    public Map<String, Set<Integer>> getCallSiteLineNumberMap() {
        return callSiteLineNumberMap;
    }

    public Map<String, Set<Integer>> getImportStatementLineNumberMap() {
        return importStatementLineNumberMap;
    }

    public Map<String, List<ApiCallSitePoint>> getApiCallSitePointMap() {
        return apiCallSitePointMap;
    }
}
