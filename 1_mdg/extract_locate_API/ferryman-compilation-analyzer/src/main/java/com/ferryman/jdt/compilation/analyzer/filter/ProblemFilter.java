package com.ferryman.jdt.compilation.analyzer.filter;

import org.eclipse.jdt.core.compiler.IProblem;

import java.io.File;
import java.util.Set;

public interface ProblemFilter {
    Integer CONSTRUCTOR_ERROR = 134217858;

    Integer ABSTRACTED_METHOD_NOT_IMPLEMENT_ERROR = 67109264;

    Integer PARAMETER_MISMATCH = 67108979;

    Set<String> IGNORED_FILE_NAMES = Set.of("module-info.java", "package-info.java");

    //the above is the ignored error type id
    Integer INFER_ELIDED_TYPES_ERROR = 16778094;

    Integer HIERARCHY_ERROR = 16777543;

    Integer UNINITIALIZED_FINAL_FIELD = 33554513;

    Integer INFER_INVOCATION_TYPE_ERROR = 16778275;

    Integer DANGLING_REFERENCE_ERROR = 603979903;

    Integer TARGET_NOT_FUNCTIONAL_INTERFACE = 553648781;

    Integer UNCLASSIFIED = 0;

    boolean filter(File sourceCodeFile, IProblem problem);
}
