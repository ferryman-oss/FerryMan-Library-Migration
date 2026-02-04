package com.ferryman.maven.dependency;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileReader;
import cn.hutool.core.util.StrUtil;
import com.ferryman.maven.dependency.property.DependencyProperty;
import com.ferryman.maven.dependency.action.MavenDependencyAction;
import fr.dutra.tools.maven.deptree.core.InputType;
import fr.dutra.tools.maven.deptree.core.Node;
import fr.dutra.tools.maven.deptree.core.Parser;
import org.apache.maven.model.Dependency;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class SingleMavenProjectTreeResolver extends DependencyTreeResolver {
    private static final String SEPARATOR = System.getProperty("path.separator");
    private static final String POM_FILE_NAME = "pom.xml";
    private final File projectDir; // maven project directory
    private final String moduleName; // module name
    private final File pomFile; // pom file
    private final MavenDependencyAction dependencyAction; // maven dependency action, e.g., clean, package
    private final DependencyNode treeRootNode; // root node of the dependency tree
    private final Map<String, File> jarFileMap; // short signature of the dependency ---> corresponding jar file
    private final Map<String, String> dependencyVersionMap; // short signature of the dependency ---> the version of the dependency
    private final Map<String, DependencyNode> parentDependencyMap; // child dependency short signature  ---> father dependency
    private String classpathFileName;
    private String dependencyTreeName;
    private DependencyProperty dependencyProperty; // dependency property

    protected SingleMavenProjectTreeResolver(String projectDir, String moduleName, String classpathFileName,
                                             String dependencyTreeFileName) throws FileNotFoundException {
        this(FileUtil.file(projectDir), moduleName, classpathFileName, dependencyTreeFileName);
    }

    public SingleMavenProjectTreeResolver(File projectDir, String moduleName, String classpathFileName, String dependencyTreeName) throws FileNotFoundException {
        this.projectDir = projectDir;
        this.pomFile = FileUtil.file(projectDir, POM_FILE_NAME);
        if (!FileUtil.exist(pomFile)) {
            throw new FileNotFoundException("POM file not found at: " + pomFile.getAbsolutePath());
        }
        this.moduleName = moduleName;
        this.dependencyAction = new MavenDependencyAction(pomFile, classpathFileName, dependencyTreeName);
        this.parentDependencyMap = new HashMap<>();
        // init the tree structure
        List<File> dependencyJars = getDependencyJars();
        Node dependencyTree = initDependencyTree();
        this.jarFileMap = new HashMap<>();
        this.dependencyVersionMap = new HashMap<>();
        initJarFileMap(dependencyTree, dependencyJars);

        treeRootNode = new DependencyNode(dependencyTree.getGroupId(), dependencyTree.getArtifactId(), dependencyTree.getVersion(), dependencyTree.getScope(), null, moduleName);
        traverseDependencyTree(dependencyTree, treeRootNode);
    }

    private Node initDependencyTree() {
        File treeTextFile = dependencyAction.getDependencyTreeFile();

        Node treeNode = null;
        try {
            InputType type = InputType.TEXT;
            Reader r = new BufferedReader(new InputStreamReader(Files.newInputStream(treeTextFile.toPath()), StandardCharsets.UTF_8));
            Parser parser = type.newParser();
            treeNode = parser.parse(r);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize the dependency tree node. Reason: " + e.getMessage(), e);
        }
        return treeNode;
    }

    private void initJarFileMap(Node dependencyTree, List<File> jarFileList) {
        for (Node childNode : dependencyTree.getChildNodes()) {
            traverseDependencyTreeToGetJarFileMap(childNode, jarFileList);
        }
    }

    private void traverseDependencyTreeToGetJarFileMap(Node node, List<File> jarFileList) {
        if (node == null) return;

        // copy operation
        if (node.getScope().equals("system")) {
            Dependency dependency = POMFileHelper.getDependency(pomFile, node.getGroupId(), node.getArtifactId());
            if (dependency == null) return;
            String systemPath = dependency.getSystemPath();
            systemPath = POMFileHelper.normalize(pomFile, systemPath);
            String jarFileName = FileUtil.getName(systemPath);
            File jarFile = selectJarFileByName(jarFileList, jarFileName);
            String dependencySignature = DependencyNode.getShortSignature(node.getGroupId(), node.getArtifactId());
            jarFileMap.put(dependencySignature, jarFile);
            dependencyVersionMap.put(dependencySignature, node.getVersion());
            // system jar file is defined by developers, so do not consider its dependent libraries
        } else {
            String groupId = node.getGroupId();
            String artifactId = node.getArtifactId();
            String version = node.getVersion();
            File jarFile = selectJarFileByGroupIdAndArtifactId(jarFileList, groupId, artifactId, version);
            String dependencySignature = DependencyNode.getShortSignature(node.getGroupId(), node.getArtifactId());
            jarFileMap.put(dependencySignature, jarFile);
            dependencyVersionMap.put(dependencySignature, node.getVersion());

            for (Node childNode : node.getChildNodes()) {
                traverseDependencyTreeToGetJarFileMap(childNode, jarFileList);
            }
        }
    }

    private File selectJarFileByName(List<File> jarFileList, String fileName) {
        for (File jarFile : jarFileList) {
            if (jarFile.getAbsolutePath().contains(fileName)) return jarFile;
        }
        return null;
    }

    private File selectJarFileByGroupIdAndArtifactId(List<File> jarFileList, String groupId, String artifactId, String version) {
        String normalizedGroupId = groupId.replace(".", File.separator);
        for (File jarFile : jarFileList) {
            String absolutePath = jarFile.getAbsolutePath();
            if (absolutePath.contains(normalizedGroupId) && absolutePath.contains(artifactId) && absolutePath.contains(version))
                return jarFile;
        }
        return null;
    }

    private void traverseDependencyTree(Node dependencyTree, DependencyNode treeNode) {
        for (Node childNode : dependencyTree.getChildNodes()) {
            String shortSignature = DependencyNode.getShortSignature(childNode.getGroupId(), childNode.getArtifactId());

            DependencyNode node = new DependencyNode(childNode.getGroupId(), childNode.getArtifactId(), childNode.getVersion(), childNode.getScope(),
                    jarFileMap.getOrDefault(shortSignature, null), moduleName);

            treeNode.addChildNode(node);
            parentDependencyMap.put(node.getShortSignature(), treeNode);
            traverseDependencyTree(childNode, node);
        }
    }

    @Override
    public Map<String, String> getDependencyVersionMap() {
        return dependencyVersionMap;
    }

    @Override
    public List<File> getDependencyJars() {
        File file = dependencyAction.getClassPathFile();
        String classpathContent = new FileReader(file).readString();
        List<String> jarFilePathList = Arrays.asList(classpathContent.split(SEPARATOR));
        return jarFilePathList.stream().filter(StrUtil::isNotEmpty).map(FileUtil::file).collect(Collectors.toList());
    }

    @Override
    public String getArtifactId() {
        return treeRootNode.getArtifactId();
    }

    @Override
    public String getGroupId() {
        return treeRootNode.getGroupId();
    }

    @Override
    public String getVersion() {
        return treeRootNode.getVersion();
    }

    @Override
    public DependencyNode getParentDependency(DependencyNode dependencyNode) {
        return parentDependencyMap.get(dependencyNode.getShortSignature());
    }

    @Override
    public DependencyNode getTreeRootNode() {
        return treeRootNode;
    }

    public File getProjectDir() {
        return projectDir;
    }

    public File getPomFile() {
        return pomFile;
    }

    public Map<String, File> getJarFileMap() {
        return jarFileMap;
    }

    @Override
    public boolean packageProject() {
        File targetDir = dependencyAction.packageProject();
        return FileUtil.exist(targetDir);
    }

    @Override
    public DependencyProperty getDependencyProperty() {
        if (this.dependencyProperty == null) {
            this.dependencyProperty = new DependencyProperty(projectDir, treeRootNode, getDependencyJars());
        }
        return dependencyProperty;
    }

    @Override
    public String getModuleName() {
        return moduleName;
    }

}
