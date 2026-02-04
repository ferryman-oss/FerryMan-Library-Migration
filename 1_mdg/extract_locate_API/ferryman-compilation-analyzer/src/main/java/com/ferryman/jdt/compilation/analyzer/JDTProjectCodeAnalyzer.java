package com.ferryman.jdt.compilation.analyzer;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileNameUtil;
import cn.hutool.core.io.file.FileReader;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

public class JDTProjectCodeAnalyzer {
    private static final Logger log = LoggerFactory.getLogger(JDTProjectCodeAnalyzer.class);
    private static final String ENCODING = "UTF-8";
    private static final Integer MAX_THREAD_NUMBER = 100;
    final private String[] sourceCodePathArray;
    final private List<String> classpathList;
    final private List<String> sourcepatchList;
    final JDKVersionEnum jdkVersionEnum;
    final private AnalysisRequester analysisRequester; // file ast requester

    public JDTProjectCodeAnalyzer(String[] sourceCodePathArray, List<String> classpathList, List<String> sourcepatchList,
                                  JDKVersionEnum jdkVersionEnum, AnalysisRequester analysisRequester) {
        if (sourceCodePathArray == null) {
            throw new IllegalArgumentException("`sourceCodePathArray` cannot be null. Please provide valid source code.");
        }
        if (analysisRequester == null) {
            throw new IllegalArgumentException("`fileASTRequestor` cannot be null. Please provide valid file AST requestor.");
        }

        this.sourceCodePathArray = sourceCodePathArray;
        this.classpathList = Optional.ofNullable(classpathList).orElse(new ArrayList<>());
        this.sourcepatchList = Optional.ofNullable(sourcepatchList).orElse(new ArrayList<>());
        this.jdkVersionEnum = jdkVersionEnum;
        this.analysisRequester = analysisRequester;
    }

    // need to invoke this method
    public void acceptCompilationUnits() {
        int threads = Integer.min(Runtime.getRuntime().availableProcessors(), MAX_THREAD_NUMBER);
        ExecutorService executor = cn.hutool.core.thread.ThreadUtil.newExecutor(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (String sourceCodePath : sourceCodePathArray) {
            futures.add(executor.submit(() -> parseAndAccept(sourceCodePath)));
        }

        try {
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception ignored) {
                }
            }
        } finally {
            executor.shutdown();
        }
    }

    private void parseAndAccept(String sourceCodePath) {
        Map<String, String> options = JavaCore.getOptions();
        options.put(JavaCore.COMPILER_COMPLIANCE, jdkVersionEnum.getJdkVersion());
        options.put(JavaCore.COMPILER_CODEGEN_TARGET_PLATFORM, jdkVersionEnum.getJdkVersion());
        options.put(JavaCore.COMPILER_SOURCE, jdkVersionEnum.getJdkVersion());

        int jlsLevel = toJLSLevel(jdkVersionEnum.getJdkVersion());
        ASTParser parser = ASTParser.newParser(jlsLevel);
        parser.setUnitName(FileNameUtil.getName(sourceCodePath));
        parser.setSource(new FileReader(sourceCodePath).readString().toCharArray());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setCompilerOptions(options);

        parser.setResolveBindings(true);
        parser.setBindingsRecovery(true);
        parser.setStatementsRecovery(true);

        // set parser environment
        String[] encodings = new String[sourcepatchList.size()];
        Arrays.fill(encodings, ENCODING);
        parser.setEnvironment(
                this.classpathList.toArray(new String[0]),
                this.sourcepatchList.toArray(new String[0]),
                encodings,
                true
        );

        try {
            CompilationUnit ast = (CompilationUnit) parser.createAST(new NullProgressMonitor());
            File file = FileUtil.file(sourceCodePath);
            analysisRequester.accept(file, ast);
        } catch (Throwable e) {
            log.error("CodeCompilationAnalysisError: ", e);
        }
    }

    private static int toJLSLevel(String version) {
        if (version.startsWith("1.")) {
            int minor = Integer.parseInt(version.substring(2));
            if (minor == 8) {
                return AST.JLS8;
            }
            return AST.getJLSLatest();
        }
        try {
            int major = Integer.parseInt(version);
            return switch (major) {
                case 9 -> AST.JLS9;
                case 10 -> AST.JLS10;
                case 11 -> AST.JLS11;
                case 12 -> AST.JLS12;
                case 13 -> AST.JLS13;
                case 14 -> AST.JLS14;
                case 15 -> AST.JLS15;
                case 16 -> AST.JLS16;
                case 17 -> AST.JLS17;
                case 18 -> AST.JLS18;
                case 19 -> AST.JLS19;
                case 20 -> AST.JLS20;
                case 21 -> AST.JLS21;
                case 22 -> AST.JLS22;
                default -> AST.getJLSLatest();
            };
        } catch (NumberFormatException e) {
            return AST.getJLSLatest();
        }
    }
}
