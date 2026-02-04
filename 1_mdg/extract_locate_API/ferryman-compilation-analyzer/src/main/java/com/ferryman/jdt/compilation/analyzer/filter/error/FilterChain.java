package com.ferryman.jdt.compilation.analyzer.filter.error;

import com.ferryman.jdt.compilation.analyzer.filter.ProblemFilter;
import org.eclipse.jdt.core.compiler.IProblem;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class FilterChain implements ProblemFilter {

    private final List<ProblemFilter> filterList;

    public FilterChain(Map<String, File> javaCodeFileMap) {
        filterList = new ArrayList<>();
        addFilter(new LogFilter());
    }

    public void addFilter(ProblemFilter filter) {
        this.filterList.add(filter);
    }

    @Override
    public boolean filter(File sourceCodeFile, IProblem problem) {
        for (ProblemFilter filter : filterList) {
            if (!filter.filter(sourceCodeFile, problem)) return false;
        }
        return true;
    }
}
