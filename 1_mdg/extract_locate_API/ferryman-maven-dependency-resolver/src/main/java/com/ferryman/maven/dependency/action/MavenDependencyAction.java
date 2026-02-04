package com.ferryman.maven.dependency.action;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.ferryman.common.util.CommandUtil;
import com.ferryman.common.util.OSUtil;

import java.io.File;
import java.io.IOException;

public class MavenDependencyAction implements DependencyAction {
    private static final String DEFAULT_DEPENDENCY_TREE_FILE_PATH = "target" + File.separator + "dependency-tree.txt";
    private static final String DEFAULT_CLASSPATH_FILE_PATH = "target" + File.separator + "classpath.txt";
    private static final String CLEAN_PROJECT_COMMAND = "mvn clean";
    private static final String INSTALL_PROJECT_COMMAND = "mvn install -DskipTests";
    private static final String PACKAGE_PROJECT_COMMAND = "mvn clean package -DskipTests";
    private static final String GENERATE_DEPENDENCY_TREE_COMMAND_TEMPLATE =
            OSUtil.isWindows() ? "mvn dependency:tree -DoutputFile=\"{}\"" : "mvn dependency:tree -DoutputFile={}";
    private static final String BUILD_CLASSPATH_COMMAND_TEMPLATE =
            OSUtil.isWindows() ? "mvn dependency:build-classpath -\"Dmdep.outputFile\"=\"{}\"" : "mvn dependency:build-classpath -Dmdep.outputFile={}";
    private File pomFile;
    private File projectDir;
    private String classpathFileName;
    private String dependencyTreeFileName;
    private String generateDependencyTreeCommand;
    private String buildClasspathCommand;

    public MavenDependencyAction(File pomFile, String classpathFileName, String dependencyTreeFileName) {
        if (classpathFileName == null) classpathFileName = DEFAULT_CLASSPATH_FILE_PATH;
        if (dependencyTreeFileName == null) dependencyTreeFileName = DEFAULT_DEPENDENCY_TREE_FILE_PATH;

        this.pomFile = pomFile;
        this.projectDir = FileUtil.getParent(pomFile, 1);
        this.classpathFileName = classpathFileName;
        this.dependencyTreeFileName = dependencyTreeFileName;
        this.generateDependencyTreeCommand = StrUtil.format(GENERATE_DEPENDENCY_TREE_COMMAND_TEMPLATE, dependencyTreeFileName);
        this.buildClasspathCommand = StrUtil.format(BUILD_CLASSPATH_COMMAND_TEMPLATE, classpathFileName);
    }

    public File getPomFile() {
        return pomFile;
    }

    public File getProjectDir() {
        return projectDir;
    }

    @Override
    public File buildClassPath() {
        File classpathFile = FileUtil.file(projectDir, classpathFileName);
        try {
            CommandUtil.execCommand(projectDir, buildClasspathCommand);
        } catch (IOException | InterruptedException ignored) {
        }

        return classpathFile;
    }

    @Override
    public File getClassPathFile() {
        return FileUtil.file(projectDir, classpathFileName);
    }

    @Override
    public File generateDependencyTree() {
        File treeTextFile = FileUtil.file(projectDir, dependencyTreeFileName);
        try {
            CommandUtil.execCommand(projectDir, generateDependencyTreeCommand);
        } catch (IOException | InterruptedException ignored) {
        }

        return treeTextFile;
    }

    @Override
    public File getDependencyTreeFile() {
        return FileUtil.file(projectDir, dependencyTreeFileName);
    }

    @Override
    public void cleanProject() {
        try {
            CommandUtil.execCommand(projectDir, CLEAN_PROJECT_COMMAND);
        } catch (IOException | InterruptedException ignored) {
        }
    }

    @Override
    public File packageProject() {
        File targetDir = FileUtil.file(projectDir, "target");
        try {
            String output = CommandUtil.execCommand(projectDir, PACKAGE_PROJECT_COMMAND);
        } catch (IOException | InterruptedException e) {
        }
        return targetDir;
    }

    @Override
    public File installProject() {
        File targetDir = FileUtil.file(projectDir, "target");
        try {
            String output = CommandUtil.execCommand(projectDir, INSTALL_PROJECT_COMMAND);
        } catch (IOException | InterruptedException e) {
        }
        return targetDir;
    }
}
