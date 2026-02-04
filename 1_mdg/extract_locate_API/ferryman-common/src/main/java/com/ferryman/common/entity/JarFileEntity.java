package com.ferryman.common.entity;

import java.io.File;

public class JarFileEntity {
    String librarySignature;
    File jarFile;

    public JarFileEntity() {

    }

    public JarFileEntity(String librarySignature, File jarFile) {
        this.librarySignature = librarySignature;
        this.jarFile = jarFile;
    }

    public File getJarFile() {
        return jarFile;
    }

    public String getLibrarySignature() {
        return librarySignature;
    }

    public void setJarFile(File jarFile) {
        this.jarFile = jarFile;
    }

    public void setLibrarySignature(String librarySignature) {
        this.librarySignature = librarySignature;
    }
}
