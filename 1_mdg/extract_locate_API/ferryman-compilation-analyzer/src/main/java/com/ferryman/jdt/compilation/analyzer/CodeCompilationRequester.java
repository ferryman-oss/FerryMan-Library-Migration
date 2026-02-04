package com.ferryman.jdt.compilation.analyzer;

import cn.hutool.core.lang.Pair;
import lombok.Getter;
import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Getter
public class CodeCompilationRequester extends AnalysisRequester {
    private final List<Pair<File, CompilationUnit>> compilationUnitList = new CopyOnWriteArrayList<>(); // pair<file, corresponding AST>
    private final Map<String, CompilationUnit> codeFileASTMap = new ConcurrentHashMap<>(); // code file absolute path ---> AST Structure

    @Override
    public void accept(File codeFile, CompilationUnit ast) {
        this.compilationUnitList.add(new Pair<>(codeFile, ast));
        this.codeFileASTMap.put(codeFile.getAbsolutePath(), ast);
    }
}
