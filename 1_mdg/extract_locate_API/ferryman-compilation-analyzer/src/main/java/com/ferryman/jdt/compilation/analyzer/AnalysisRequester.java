package com.ferryman.jdt.compilation.analyzer;

import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;

public abstract class AnalysisRequester {
    public synchronized void accept(File codeFile, CompilationUnit ast) {
    }
}
