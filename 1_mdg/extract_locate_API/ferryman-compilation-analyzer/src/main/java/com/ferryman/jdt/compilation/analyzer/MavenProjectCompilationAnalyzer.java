package com.ferryman.jdt.compilation.analyzer;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileNameUtil;
import com.ferryman.jdt.compilation.analyzer.domain.DeprecationResult;
import com.ferryman.jdt.compilation.analyzer.domain.ErrorResult;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;
import com.ferryman.common.util.URLUtil;
import com.ferryman.maven.dependency.DependencyTreeResolver;
import com.ferryman.maven.dependency.module.MavenModule;
import com.ferryman.maven.dependency.module.MavenProjectModel;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.internal.compiler.problem.DefaultProblem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;

public class MavenProjectCompilationAnalyzer {
    private static final Logger log = LoggerFactory.getLogger(MavenProjectCompilationAnalyzer.class);

    private final MavenProjectModel projectModel;
    private final Map<String, File> javaCodeFileMap; // java fully qualified class name ---> its File Object
    private final Map<String, SingleModuleCompilationAnalyzer> compilationAnalyzerMap; // module name ---> single module complication analysis result
    private final File projectRootDir;
    private final Map<String, CompilationUnit> codeFileASTMap;
    private final JDKVersionEnum jdkVersionEnum;
    private final List<String> classpathList; // all target, classes-target file path of the client project
    private List<ErrorResult> errorResults;
    private List<DeprecationResult> deprecationResults;

    public MavenProjectCompilationAnalyzer(String projectPath, JDKVersionEnum jdkVersionEnum) throws Exception {
        this(FileUtil.file(projectPath), jdkVersionEnum);
    }

    public MavenProjectCompilationAnalyzer(File projectPath, JDKVersionEnum jdkVersionEnum) throws Exception {
        if (!FileUtil.isDirectory(projectPath)) {
            throw new IllegalArgumentException("`projectPath` must be an existing directory, but was: " + projectPath);
        }

        this.projectModel = new MavenProjectModel(projectPath, null, null);
        this.compilationAnalyzerMap = new HashMap<>();
        this.javaCodeFileMap = new HashMap<>();
        this.projectRootDir = projectModel.getRootProjectDir();
        this.codeFileASTMap = new HashMap<>();
        this.errorResults = null;
        this.deprecationResults = null;
        this.jdkVersionEnum = jdkVersionEnum;
        this.classpathList = projectModel.getClasspathList();

        MavenModule rootModule = projectModel.getRootModule();
        initMavenModuleEnv(rootModule);
        traverseModules(rootModule);
    }

    private void initMavenModuleEnv(MavenModule module) {
        if (module.getModulePom()) {
            // if is a pom parent module
            for (MavenModule subModule : module.getSubModules()) {
                initMavenModuleEnv(subModule);
            }
        } else {
            File sourceDirectory = module.getSourceDirectory();
            File testcaseDirectory = module.getTestcaseDirectory();
            processDir(sourceDirectory);
            processDir(testcaseDirectory);
        }
    }

    private void processDir(File sourceDir) {
        Set<String> IGNORED_FILE_NAMES = Set.of("module-info.java", "package-info.java");
        FileUtil.walkFiles(sourceDir, file -> {
            if ("java".equals(FileUtil.getSuffix(file)) && !IGNORED_FILE_NAMES.contains(FileNameUtil.getName(file))) {
                String relativePath = URLUtil.getRelativePath(file, sourceDir);
                String className = relativePath.replace("\\", ".").replace("/", ".");
                className = className.substring(0, relativePath.length() - 5); // remove ".java" suffix
                javaCodeFileMap.put(className, file);
            }
        });
    }

    private void traverseModules(MavenModule module) {
        if (module.getModulePom()) {
            for (MavenModule subModule : module.getSubModules()) {
                traverseModules(subModule);
            }
        } else {
            SingleModuleCompilationAnalyzer analyzer = new SingleModuleCompilationAnalyzer(module.getTreeResolver(), module, classpathList,
                    javaCodeFileMap, true, jdkVersionEnum);
            Map<String, CompilationUnit> astMap = analyzer.getCodeFileASTMap();
            codeFileASTMap.putAll(astMap);
            compilationAnalyzerMap.put(module.getModuleDir().getAbsolutePath(), analyzer);
        }
    }

    public Map<String, SingleModuleCompilationAnalyzer> getAnalyzerResultMap() {
        return compilationAnalyzerMap;
    }

    public List<ErrorResult> getErrorResults() {
        if (errorResults == null) {
            errorResults = getErrorResults(false);
        }
        return errorResults;
    }

    public List<ErrorResult> getErrorResults(boolean logging) {
        if (errorResults != null) {
            return errorResults;
        }

        Map<String, SingleModuleCompilationAnalyzer> analyzerResultMap = getAnalyzerResultMap();
        List<ErrorResult> errorResultList = new ArrayList<>();

        analyzerResultMap.forEach((modulePath, compilationAnalyzer) -> {
            Map<String, List<IProblem>> codeCompilationProblemMap = compilationAnalyzer.getCodeCompilationProblemMap();
            if (codeCompilationProblemMap.isEmpty()) return;

            if (logging) {
                log.info("## module: {}", modulePath);
            }
            String moduleName = URLUtil.getRelativePath(FileUtil.file(modulePath), projectRootDir);
            DependencyTreeResolver oldTreeResolver = projectModel.getModuleDependencyMap().get(moduleName);
            DependencyTreeResolver newTreeResolver = compilationAnalyzer.getTreeResolver();
            codeCompilationProblemMap.forEach((codeFile, problems) -> {
                StringBuilder sb = new StringBuilder();
                for (IProblem problem : problems) {
                    if (problem.isError()) {
                        ErrorResult errorResult = new ErrorResult();
                        errorResult.setModuleName(moduleName);

                        String[] arguments = problem.getArguments();
                        sb.append(Arrays.toString(arguments));
                        sb.append("   ");
                        sb.append(problem.getMessage());
                        sb.append(", ");

                        errorResult.setCodeFile(FileUtil.file(codeFile));
                        errorResult.setOldAST(codeFileASTMap.get(codeFile));
                        errorResult.setNewAST(codeFileASTMap.get(codeFile));
                        errorResult.setOldTreeResolver(oldTreeResolver);
                        errorResult.setNewTreeResolver(newTreeResolver);
                        errorResult.setFilePath(codeFile);
                        errorResult.setErrorMessage(problem.getMessage());
                        errorResult.setErrorId(problem.getID());
                        errorResult.setErrorType(ProblemIdMapping.getErrorType(problem.getID()));
                        errorResult.setErrorLineNumber(problem.getSourceLineNumber());
                        errorResult.setOriginatingFileName(FileUtil.getName(new String(problem.getOriginatingFileName())));
                        errorResult.setArguments(Arrays.asList(problem.getArguments()));
                        errorResult.setProblem((DefaultProblem) problem);
                        errorResultList.add(errorResult);
                    }
                    if (logging) {
                        log.info("  ## {}: {}", codeFile, sb);
                    }
                }
            });
        });

        this.errorResults = errorResultList;
        return errorResultList;
    }


    public List<DeprecationResult> getDeprecationResults() {
        if (deprecationResults == null) {
            deprecationResults = getDeprecationResults(false);
        }
        return deprecationResults;
    }

    public List<DeprecationResult> getDeprecationResults(boolean logging) {
        if (deprecationResults != null) return deprecationResults;

        Map<String, SingleModuleCompilationAnalyzer> analyzerResultMap = getAnalyzerResultMap();
        List<DeprecationResult> deprecatedResultList = new ArrayList<>();

        analyzerResultMap.forEach((modulePath, compilationAnalyzer) -> {
            Map<String, List<IProblem>> codeCompilationProblemMap = compilationAnalyzer.getCodeCompilationProblemMap();
            if (codeCompilationProblemMap.isEmpty()) return;

            if (logging) {
                log.info("## module: {}", modulePath);
            }
            String moduleName = URLUtil.getRelativePath(FileUtil.file(modulePath), projectRootDir);
            DependencyTreeResolver oldTreeResolver = projectModel.getModuleDependencyMap().get(moduleName);
            DependencyTreeResolver newTreeResolver = compilationAnalyzer.getTreeResolver();
            codeCompilationProblemMap.forEach((codeFile, problems) -> {

                StringBuilder sb = new StringBuilder();
                for (IProblem problem : problems) {
                    if (problem.isWarning()) {
                        DeprecationResult deprecatedResult = new DeprecationResult();
                        deprecatedResult.setModuleName(moduleName);

                        String[] arguments = problem.getArguments();
                        sb.append(Arrays.toString(arguments));
                        sb.append("   ");
                        sb.append(problem.getMessage());
                        sb.append(", ");

                        deprecatedResult.setCodeFile(FileUtil.file(codeFile));
                        deprecatedResult.setOldTreeResolver(oldTreeResolver);
                        deprecatedResult.setNewTreeResolver(newTreeResolver);
                        deprecatedResult.setOldAST(codeFileASTMap.get(codeFile));
                        deprecatedResult.setNewAST(codeFileASTMap.get(codeFile));
                        deprecatedResult.setFilePath(codeFile);
                        deprecatedResult.setDeprecatedMessage(problem.getMessage());
                        deprecatedResult.setDeprecatedId(problem.getID());
                        deprecatedResult.setDeprecatedType(ProblemIdMapping.getErrorType(problem.getID()));
                        deprecatedResult.setDeprecatedLineNumber(problem.getSourceLineNumber());
                        deprecatedResult.setOriginatingFileName(FileUtil.getName(new String(problem.getOriginatingFileName())));
                        deprecatedResult.setArguments(Arrays.asList(problem.getArguments()));
                        deprecatedResult.setProblem((DefaultProblem) problem);
                        deprecatedResultList.add(deprecatedResult);
                    }
                    if (logging) {
                        log.info("  ## {}: {}", codeFile, sb);
                    }
                }
            });
        });
        this.deprecationResults = deprecatedResultList;
        return deprecatedResultList;
    }

    public MavenProjectModel getProjectModel() {
        return projectModel;
    }
}
