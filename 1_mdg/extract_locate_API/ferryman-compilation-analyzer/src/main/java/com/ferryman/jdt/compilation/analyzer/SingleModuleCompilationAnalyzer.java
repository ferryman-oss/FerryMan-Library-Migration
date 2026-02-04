package com.ferryman.jdt.compilation.analyzer;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileNameUtil;
import cn.hutool.core.lang.Pair;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;
import com.ferryman.jdt.compilation.analyzer.filter.deprecation.DeprecationFilter;
import com.ferryman.jdt.compilation.analyzer.filter.error.FilterChain;
import com.ferryman.maven.dependency.DependencyTreeResolver;
import com.ferryman.maven.dependency.SingleMavenProjectTreeResolver;
import com.ferryman.maven.dependency.module.MavenModule;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.CompilationUnit;

import java.io.File;
import java.util.*;

@Slf4j
public class SingleModuleCompilationAnalyzer {
    private final Map<String, File> javaCodeFileMap; // java fully qualified class name ---> its File Object
    private final DependencyTreeResolver treeResolver;
    private List<File> javaCodeFileList;
    private final Map<String, List<IProblem>> codeCompilationProblemMap;
    private final List<String> dependencyJars;
    private final JDKVersionEnum jdkVersionEnum;
    private CodeCompilationAnalyzer compilationAnalyzer;
    private final boolean needAnalysis;

    protected SingleModuleCompilationAnalyzer(SingleMavenProjectTreeResolver treeResolver, MavenModule module, List<String> classpathList, Map<String, File> javaCodeFileMap,
                                              JDKVersionEnum jdkVersionEnum) {
        this(treeResolver, module, classpathList, javaCodeFileMap, true, jdkVersionEnum);
    }

    protected SingleModuleCompilationAnalyzer(SingleMavenProjectTreeResolver treeResolver, MavenModule module, List<String> classpathList, Map<String, File> javaCodeFileMap,
                                              boolean needAnalysis, JDKVersionEnum jdkVersionEnum) {
        this.javaCodeFileMap = javaCodeFileMap;
        this.treeResolver = treeResolver;
        codeCompilationProblemMap = new HashMap<>();
        this.needAnalysis = needAnalysis;
        this.jdkVersionEnum = jdkVersionEnum;
        this.dependencyJars = new ArrayList<>(treeResolver.getDependencyJars().stream()
                .map(File::getAbsolutePath).toList());
        dependencyJars.addAll(Optional.ofNullable(classpathList).orElse(new ArrayList<>()));

        analysisAllProjectJavaFile(List.of(module.getSourceDirectory(), module.getTestcaseDirectory()));
    }

    private void analysisAllProjectJavaFile(List<File> projectSourceList) {
        Set<String> IGNORED_FILE_NAMES = Set.of("module-info.java", "package-info.java");

        javaCodeFileList = new ArrayList<>();
        for (File sourceDirectory : projectSourceList) {
            if (FileUtil.exist(sourceDirectory)) {
                FileUtil.walkFiles(sourceDirectory, file -> {
                    if ("java".equals(FileUtil.getSuffix(file)) && !IGNORED_FILE_NAMES.contains(FileNameUtil.getName(file))) {
                        javaCodeFileList.add(file);
                    }
                });
            }
        }

        String[] sourceCodeArray = javaCodeFileList.stream().map(File::getAbsolutePath).toArray(String[]::new);
        this.compilationAnalyzer = new CodeCompilationAnalyzer(sourceCodeArray, dependencyJars, List.of(), jdkVersionEnum);
        if (needAnalysis) {
            analysisErrorAndWarning(compilationAnalyzer);
        }
    }

    private void analysisErrorAndWarning(CodeCompilationAnalyzer analyzer) {
        // First retrieve Error
        FilterChain filterChain = new FilterChain(javaCodeFileMap);
        List<Pair<File, IProblem>> errorResult = analyzer.analysisError();
        for (Pair<File, IProblem> errorPair : errorResult) {
            if (filterChain.filter(errorPair.getKey(), errorPair.getValue())) {
                addToProblemMap(errorPair);
            }
        }

        // Then retrieve Warning
        DeprecationFilter deprecationFilter = new DeprecationFilter(javaCodeFileMap);
        List<Pair<File, IProblem>> warningResult = analyzer.analysisWarning();
        for (Pair<File, IProblem> warningPair : warningResult) {
            if (deprecationFilter.filter(warningPair.getKey(), warningPair.getValue())) {
                addToProblemMap(warningPair);
            }
        }
    }

    private void addToProblemMap(Pair<File, IProblem> problemPair) {
        File codeFile = problemPair.getKey();
        List<IProblem> problemList = codeCompilationProblemMap.getOrDefault(codeFile.getAbsolutePath(), new ArrayList<>());
        problemList.add(problemPair.getValue());
        codeCompilationProblemMap.put(codeFile.getAbsolutePath(), problemList);
    }

    public DependencyTreeResolver getTreeResolver() {
        return treeResolver;
    }

    public List<File> getJavaCodeFileList() {
        return javaCodeFileList;
    }

    public Map<String, List<IProblem>> getCodeCompilationProblemMap() {
        return codeCompilationProblemMap;
    }

    public Map<String, CompilationUnit> getCodeFileASTMap() {
        return this.compilationAnalyzer.getCodeFileASTMap();
    }
}
