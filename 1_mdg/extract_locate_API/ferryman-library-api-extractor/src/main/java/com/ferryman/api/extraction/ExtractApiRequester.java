package com.ferryman.api.extraction;

import com.ferryman.api.extraction.visitor.ExtractApiVisitor;
import com.ferryman.common.entity.ApiSignature;
import com.ferryman.jdt.compilation.analyzer.AnalysisRequester;
import lombok.Getter;
import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

@Getter
public class ExtractApiRequester extends AnalysisRequester {
    private final List<ApiSignature> classApiSignatureList;
    private final List<ApiSignature> methodApiSignatureList;
    private final List<ApiSignature> fieldApiSignatureList;

    public ExtractApiRequester() {
        this.classApiSignatureList = new ArrayList<>();
        this.methodApiSignatureList = new ArrayList<>();
        this.fieldApiSignatureList = new ArrayList<>();
    }

    @Override
    public synchronized void accept(File codeFile, CompilationUnit ast) {
        super.accept(codeFile, ast);
        ExtractApiVisitor extractApiVisitor = new ExtractApiVisitor(ast);
        ast.accept(extractApiVisitor);
        this.classApiSignatureList.addAll(extractApiVisitor.getClassApiSignatureList());
        this.methodApiSignatureList.addAll(extractApiVisitor.getMethodApiSignatureList());
        this.fieldApiSignatureList.addAll(extractApiVisitor.getFieldApiSignatureList());
    }
}
