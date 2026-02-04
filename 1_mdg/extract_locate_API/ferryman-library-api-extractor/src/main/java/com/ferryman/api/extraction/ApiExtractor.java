package com.ferryman.api.extraction;

import cn.hutool.core.io.FileUtil;
import com.ferryman.api.extraction.entity.ExtractLibraryApiTask;
import com.ferryman.api.extraction.entity.LibraryApiResult;
import com.ferryman.common.entity.ApiSignature;
import com.ferryman.jdt.compilation.analyzer.JDTProjectCodeAnalyzer;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

public class ApiExtractor {
    public static LibraryApiResult extractLibraryApi(List<ExtractLibraryApiTask> jarFileList) {
        LibraryApiResult apiResult = new LibraryApiResult();
        for (ExtractLibraryApiTask extractLibraryApiTask : jarFileList) {
            LibraryApiResult jarFileApiResult = extractLibraryApi(extractLibraryApiTask);
            apiResult.mergeApiResult(jarFileApiResult);
        }
        return apiResult;
    }

    public static LibraryApiResult extractLibraryApi(ExtractLibraryApiTask extractLibraryApiTask) {
        LibraryApiResult apiResult = new LibraryApiResult();

        File sourceCodeDir = extractLibraryApiTask.getSourceCodeDir();

        // Process Java files
        List<File> allJavaFiles = getAllJavaFiles(sourceCodeDir).stream().map(Path::toFile).toList();
        if (!allJavaFiles.isEmpty()) {
            String[] sourceCodePathArray = allJavaFiles.stream().map(File::getAbsolutePath).toList().toArray(new String[]{});
            
            // Build source path list for JDT to resolve types from source code
            // This includes the current library's source root and all dependency source roots
            List<String> sourcepathList = new ArrayList<>();
            // Add current library's source code directory
            sourcepathList.add(sourceCodeDir.getAbsolutePath());
            // Add dependency source code directories
            for (File dependencySourceDir : extractLibraryApiTask.getDependencySourceDirs()) {
                if (FileUtil.exist(dependencySourceDir) && FileUtil.isDirectory(dependencySourceDir)) {
                    sourcepathList.add(dependencySourceDir.getAbsolutePath());
                }
            }
            
            ExtractApiRequester requester = new ExtractApiRequester();
            // Pass sourcepathList as the third parameter (sourcepathEntries) for JDT to resolve parent classes/interfaces
            // The second parameter (classpathList) remains empty as we're using source code, not compiled classes
            JDTProjectCodeAnalyzer jdtProjectCodeAnalyzer = new JDTProjectCodeAnalyzer(sourceCodePathArray, List.of(), sourcepathList,
                    JDKVersionEnum.JDK_23, requester);
            jdtProjectCodeAnalyzer.acceptCompilationUnits();

            // add class api
            List<ApiSignature> classApiSignatureList = requester.getClassApiSignatureList();
            for (ApiSignature apiSignature : classApiSignatureList) {
                apiSignature.setBelongedLibrary(extractLibraryApiTask.getLibrarySignature());
                apiResult.addClassApi(apiSignature);
            }

            // add method api
            List<ApiSignature> methodApiSignatureList = requester.getMethodApiSignatureList();
            for (ApiSignature apiSignature : methodApiSignatureList) {
                apiSignature.setBelongedLibrary(extractLibraryApiTask.getLibrarySignature());
                apiResult.addMethodApi(apiSignature);
            }

            // add field api
            List<ApiSignature> fieldApiSignatureList = requester.getFieldApiSignatureList();
            for (ApiSignature apiSignature : fieldApiSignatureList) {
                apiSignature.setBelongedLibrary(extractLibraryApiTask.getLibrarySignature());
                apiResult.addFieldApi(apiSignature);
            }
        }

        // Process Kotlin files
        List<File> allKotlinFiles = getAllKotlinFiles(sourceCodeDir).stream().map(Path::toFile).toList();
        if (!allKotlinFiles.isEmpty()) {
            KotlinApiExtractor kotlinExtractor = new KotlinApiExtractor();
            LibraryApiResult kotlinResult = kotlinExtractor.extractFromKotlinFiles(
                    allKotlinFiles,
                    extractLibraryApiTask.getLibrarySignature()
            );
            apiResult.mergeApiResult(kotlinResult);
        }

        return apiResult;
    }

    private static List<Path> getAllJavaFiles(File sourceDir) {
        Set<String> IGNORED_FILE_NAMES = Set.of("module-info.java", "package-info.java");
        List<Path> javaFiles = null;
        try (Stream<Path> s = Files.walk(sourceDir.toPath())) {
            javaFiles = s.filter(p -> {
                        if (p.toString().endsWith(".java")) {
                            String fileName = FileUtil.getName(p.toFile());
                            return !IGNORED_FILE_NAMES.contains(fileName);
                        } else {
                            return false;
                        }
                    })
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
        return javaFiles;
    }

    private static List<Path> getAllKotlinFiles(File sourceDir) {
        Set<String> IGNORED_FILE_NAMES = Set.of("module-info.kt", "package-info.kt");
        List<Path> kotlinFiles = null;
        try (Stream<Path> s = Files.walk(sourceDir.toPath())) {
            kotlinFiles = s.filter(p -> {
                        if (p.toString().endsWith(".kt")) {
                            String fileName = FileUtil.getName(p.toFile());
                            return !IGNORED_FILE_NAMES.contains(fileName);
                        } else {
                            return false;
                        }
                    })
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
        return kotlinFiles;
    }
}
