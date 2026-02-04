package com.ferryman.maven.dependency.action;

import java.io.File;

public interface DependencyAction {

    File buildClassPath();

    File getClassPathFile();

    File generateDependencyTree();

    File getDependencyTreeFile();

    void cleanProject();

    File packageProject();

    File installProject();
}
