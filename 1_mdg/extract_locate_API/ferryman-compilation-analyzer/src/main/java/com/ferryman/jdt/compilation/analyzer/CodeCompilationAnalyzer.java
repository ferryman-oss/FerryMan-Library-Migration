package com.ferryman.jdt.compilation.analyzer;

import cn.hutool.core.lang.Pair;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public class CodeCompilationAnalyzer {
    private final List<Pair<File, CompilationUnit>> compilationUnitList; // pair<file, corresponding AST>
    private final Map<String, CompilationUnit> codeFileASTMap; // code file absolute path ---> AST Structure

    public CodeCompilationAnalyzer(String[] sourceCodePathArray, List<String> classpathList, List<String> sourcepatchList, JDKVersionEnum jdkVersionEnum) {
        if (sourceCodePathArray == null) {
            throw new IllegalArgumentException("`sourceCodePathArray` cannot be null. Please provide valid source code.");
        }

        CodeCompilationRequester requester = new CodeCompilationRequester();

        JDTProjectCodeAnalyzer jdtProjectCodeAnalyzer = new JDTProjectCodeAnalyzer(sourceCodePathArray, classpathList,
                sourcepatchList, jdkVersionEnum, requester);
        jdtProjectCodeAnalyzer.acceptCompilationUnits();

        this.codeFileASTMap = requester.getCodeFileASTMap();
        this.compilationUnitList = requester.getCompilationUnitList();
    }

    public List<Pair<File, IProblem>> analysisError() {
        List<Pair<File, IProblem>> errorProblems = new ArrayList<>();
        for (Pair<File, CompilationUnit> pair : compilationUnitList) {
            List<IProblem> errors = Stream.of(pair.getValue().getProblems())
                    .filter(IProblem::isError).toList();
            for (IProblem error : errors) {
                errorProblems.add(new Pair<>(pair.getKey(), error));
            }
        }
        return errorProblems;
    }

    public List<Pair<File, IProblem>> analysisWarning() {
        List<Pair<File, IProblem>> warningProblems = new ArrayList<>();
        for (Pair<File, CompilationUnit> pair : compilationUnitList) {
            List<IProblem> warnings = Stream.of(pair.getValue().getProblems())
                    .filter(IProblem::isWarning).toList();
            for (IProblem warning : warnings) {
                warningProblems.add(new Pair<>(pair.getKey(), warning));
            }
        }
        return warningProblems;
    }

    public List<Pair<File, CompilationUnit>> getCompilationUnitList() {
        return compilationUnitList;
    }

    public Map<String, CompilationUnit> getCodeFileASTMap() {
        return codeFileASTMap;
    }
}
