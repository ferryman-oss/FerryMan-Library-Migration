package com.ferryman.api.extraction.entity;

import lombok.Getter;
import lombok.Setter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class ExtractLibraryApiTask {

    private String groupId;

    private String artifactId;

    private String version;

    private File sourceCodeDir;

    private File outputFile;

    private List<File> dependencySourceDirs;

    public ExtractLibraryApiTask() {
        this.dependencySourceDirs = new ArrayList<>();
    }

    public ExtractLibraryApiTask(String groupId, String artifactId, String version, File sourceCodeDir, File outputFile) {
        this.groupId = groupId;
        this.artifactId = artifactId;
        this.version = version;
        this.sourceCodeDir = sourceCodeDir;
        this.outputFile = outputFile;
        this.dependencySourceDirs = new ArrayList<>();
    }

    public ExtractLibraryApiTask(String groupId, String artifactId, String version, File sourceCodeDir, File outputFile, List<File> dependencySourceDirs) {
        this.groupId = groupId;
        this.artifactId = artifactId;
        this.version = version;
        this.sourceCodeDir = sourceCodeDir;
        this.outputFile = outputFile;
        this.dependencySourceDirs = dependencySourceDirs != null ? dependencySourceDirs : new ArrayList<>();
    }

    public String getLibrarySignature() {
        return groupId + ":" + artifactId + ":" + version;
    }
}
