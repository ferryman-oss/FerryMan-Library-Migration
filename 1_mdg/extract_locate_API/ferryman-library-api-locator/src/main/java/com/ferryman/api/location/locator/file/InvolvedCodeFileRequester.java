package com.ferryman.api.location.locator.file;

import com.ferryman.api.location.locator.file.visitor.LocateFileVisitor;
import com.ferryman.jdt.compilation.analyzer.AnalysisRequester;
import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class InvolvedCodeFileRequester extends AnalysisRequester {
    private final List<InvolvedCodeFile> involvedCodeFileList = new CopyOnWriteArrayList<>();
    private final Map<String, CompilationUnit> compilationUnitMap = new ConcurrentHashMap<>();
    private final Map<String, List<String>> libraryClassNameMap; // library signature ---> list of class name in this library
    private final List<String> libraryClassNameList; // the list of all library class name

    public InvolvedCodeFileRequester(Map<String, List<String>> libraryClassNameMap) {
        this.libraryClassNameMap = libraryClassNameMap;
        this.libraryClassNameList = new ArrayList<>();
        for (List<String> classNameList : libraryClassNameMap.values()) {
            libraryClassNameList.addAll(classNameList);
        }
    }

    @Override
    public void accept(File codeFile, CompilationUnit ast) {
        compilationUnitMap.put(codeFile.getAbsolutePath(), ast);
        LocateFileVisitor locateFileVisitor = new LocateFileVisitor(libraryClassNameList);
        ast.accept(locateFileVisitor);
        if (locateFileVisitor.isUseTargetLibrary()) {
            InvolvedCodeFile involvedCodeFile = new InvolvedCodeFile();
            involvedCodeFile.setCodeFilePath(codeFile.getAbsolutePath());
            involvedCodeFile.setCodeFile(codeFile);
            this.involvedCodeFileList.add(involvedCodeFile);
        }
    }

    public Map<String, List<String>> getLibraryClassNameMap() {
        return libraryClassNameMap;
    }

    public List<String> getLibraryClassNameList() {
        return libraryClassNameList;
    }

    public List<InvolvedCodeFile> getInvolvedCodeFileList() {
        return involvedCodeFileList;
    }

    public Map<String, CompilationUnit> getCompilationUnitMap() {
        return compilationUnitMap;
    }
}
