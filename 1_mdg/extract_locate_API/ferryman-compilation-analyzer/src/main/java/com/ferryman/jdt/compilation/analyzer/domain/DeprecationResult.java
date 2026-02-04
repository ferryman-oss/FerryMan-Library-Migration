package com.ferryman.jdt.compilation.analyzer.domain;

import cn.hutool.core.annotation.PropIgnore;
import com.ferryman.maven.dependency.DependencyTreeResolver;
import lombok.Getter;
import lombok.Setter;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.internal.compiler.problem.DefaultProblem;

import java.io.File;
import java.util.List;

@Getter
@Setter
public class DeprecationResult {
    private String moduleName;

    private String deprecatedMessage;

    private String filePath;

    private Integer deprecatedId;

    private String deprecatedType;

    private Integer deprecatedLineNumber;

    private String originatingFileName;

    private List<String> arguments;

    @PropIgnore
    private File codeFile;

    @PropIgnore
    private CompilationUnit oldAST;

    @PropIgnore
    private CompilationUnit newAST;

    @PropIgnore
    private DependencyTreeResolver oldTreeResolver;

    @PropIgnore
    private DependencyTreeResolver newTreeResolver;

    @PropIgnore
    private DefaultProblem problem;


    @Override
    public String toString() {
        String sb = "DeprecationResult{" + "filePath='" + filePath + '\'' +
                ", deprecatedType='" + deprecatedType + '\'' +
                ", arguments=" + arguments +
                '}';
        return sb;
    }
}