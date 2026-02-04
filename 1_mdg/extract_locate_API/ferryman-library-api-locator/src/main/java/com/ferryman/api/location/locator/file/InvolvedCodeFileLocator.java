package com.ferryman.api.location.locator.file;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileNameUtil;
import com.ferryman.common.entity.LibraryEntity;
import com.ferryman.common.util.ClassUtil;
import com.ferryman.jdt.compilation.analyzer.JDTProjectCodeAnalyzer;
import com.ferryman.jdt.compilation.analyzer.enums.JDKVersionEnum;
import com.ferryman.maven.dependency.DependencyNode;
import com.ferryman.maven.dependency.SingleMavenProjectTreeResolver;
import com.ferryman.maven.dependency.module.MavenModule;
import com.ferryman.maven.dependency.module.MavenProjectModel;
import lombok.Getter;

import java.io.File;
import java.util.*;

@Getter
public class InvolvedCodeFileLocator {
    private final MavenProjectModel oldProjectModel;
    private final MavenProjectModel newProjectModel;
    private List<InvolvedCodeFile> involvedCodeFileList = null;
    private final JDKVersionEnum jdkVersionEnum;
    private final List<DependencyNode> originalDependencyNodeList;
    private final List<DependencyNode> targetDependencyNodeList;
    private final List<DependencyNode> allDependencyNodeList; // all dependency nodes after migration
    private Map<String, List<String>> libraryClassNameMap; // library signature ---> list of class name in this library

    public InvolvedCodeFileLocator(MavenProjectModel oldProjectModel, MavenProjectModel newProjectModel,
                                   String jdkVersion, List<LibraryEntity> originalLibraryEntityList,
                                   List<LibraryEntity> targetLibraryEntityList) {
        if (oldProjectModel == null || newProjectModel == null || jdkVersion == null ||
                originalLibraryEntityList == null || targetLibraryEntityList == null) {
            throw new IllegalArgumentException(
                    "Invalid constructor arguments: oldProjectModel, newProjectModel, jdkVersion and libraryEntityList must all be non-null."
            );
        }
        this.oldProjectModel = oldProjectModel;
        this.newProjectModel = newProjectModel;
        this.jdkVersionEnum = JDKVersionEnum.getJDKVersion(jdkVersion);
        this.originalDependencyNodeList = retrieveDependencyNode(originalLibraryEntityList, oldProjectModel);
        this.targetDependencyNodeList = retrieveDependencyNode(targetLibraryEntityList, newProjectModel);
        this.allDependencyNodeList = newProjectModel.getAllDependencyNodes();
        this.libraryClassNameMap = retrieveLibraryClassName(originalDependencyNodeList, targetDependencyNodeList);
    }

    public List<InvolvedCodeFile> locate() {
        if (involvedCodeFileList == null) {
            involvedCodeFileList = new ArrayList<>();
            List<String> classpathList = oldProjectModel.getClasspathList();
            MavenModule rootModule = oldProjectModel.getRootModule();

            traverseModules(rootModule, classpathList);
        }
        return involvedCodeFileList;
    }

    private void traverseModules(MavenModule module, List<String> classpathList) {
        if (module.getModulePom()) {
            List<MavenModule> subModules = module.getSubModules();
            for (MavenModule subModule : subModules) {
                traverseModules(subModule, classpathList);
            }
        } else {
            // indicate it is a jar pom
            SingleMavenProjectTreeResolver treeResolver = module.getTreeResolver();
            List<String> dependencyJarList = new ArrayList<>(treeResolver.getDependencyJars().stream().map(File::getAbsolutePath).toList());
            dependencyJarList.addAll(classpathList);
            if (FileUtil.exist(module.getSourceDirectory())) {
                locateInModule(module.getSourceDirectory(), dependencyJarList);
            }
            if (FileUtil.exist(module.getTestcaseDirectory())) {
                locateInModule(module.getTestcaseDirectory(), dependencyJarList);
            }
        }
    }

    private void locateInModule(File sourceDirectory, List<String> dependencyJarList) {
        List<String> javaFilePathList = getAllJavaFiles(sourceDirectory).stream().map(File::getAbsolutePath).toList();

        InvolvedCodeFileRequester involvedCodeFileRequester = new InvolvedCodeFileRequester(libraryClassNameMap);
        JDTProjectCodeAnalyzer jdtProjectCodeAnalyzer = new JDTProjectCodeAnalyzer(javaFilePathList.toArray(new String[0]), dependencyJarList, null,
                jdkVersionEnum, involvedCodeFileRequester);
        jdtProjectCodeAnalyzer.acceptCompilationUnits();

        List<InvolvedCodeFile> fileList = involvedCodeFileRequester.getInvolvedCodeFileList();
        this.involvedCodeFileList.addAll(fileList);
    }

    private List<File> getAllJavaFiles(File sourceDirectory) {
        Set<String> IGNORED_FILE_NAMES = Set.of("module-info.java", "package-info.java");
        List<File> javaFiles = new ArrayList<>();
        FileUtil.walkFiles(sourceDirectory, file -> {
            if ("java".equals(FileUtil.getSuffix(file)) && !IGNORED_FILE_NAMES.contains(FileNameUtil.getName(file))) {
                javaFiles.add(file);
            }
        });
        return javaFiles;
    }

    private Map<String, List<String>> retrieveLibraryClassName(List<DependencyNode> originalDependencyNodeList, List<DependencyNode> migratedDependencyNodeList) {
        Map<String, List<String>> libraryClassNameMap = new HashMap<>();
        List<DependencyNode> allOriginalDependencyNodes = new ArrayList<>();
        for (DependencyNode dependencyNode : originalDependencyNodeList) {
            List<DependencyNode> transitiveNodes = dependencyNode.getDependencyNodeWithTransitiveNode();
            allOriginalDependencyNodes.addAll(transitiveNodes);
        }

        List<DependencyNode> filteredDependencyNodes = new ArrayList<>();
        for (DependencyNode originalDependencyNode : allOriginalDependencyNodes) {
            if (!containsDependencyNode(originalDependencyNode, allDependencyNodeList)) {
                filteredDependencyNodes.add(originalDependencyNode);
            }
        }

        // add the original library to filtered dependency node list
        for (DependencyNode dependencyNode : originalDependencyNodeList) {
            if (!containsDependencyNode(dependencyNode, filteredDependencyNodes)) {
                filteredDependencyNodes.add(dependencyNode);
            }
        }

        for (DependencyNode dependencyNode : filteredDependencyNodes) {
            File jarFile = dependencyNode.getJarFile();
            if (FileUtil.exist(jarFile)) {
                Set<ClassUtil.ClassPair> classPairSet = ClassUtil.getClassNameFromJar(jarFile.getAbsolutePath());
                List<String> classNameList = classPairSet.stream().map(ClassUtil.ClassPair::getClassName).toList();
                libraryClassNameMap.put(dependencyNode.getSignature(), classNameList);
            }
        }
        return libraryClassNameMap;
    }

    private boolean containsDependencyNode(DependencyNode targetDependencyNode, List<DependencyNode> allDependencyNodes) {
        for (DependencyNode dependencyNode : allDependencyNodes) {
            if (Objects.equals(dependencyNode.getShortSignature(), targetDependencyNode.getShortSignature())) {
                return true;
            }
        }
        return false;
    }

    // get the dependency node in the project dependency tree by the library entity
    private List<DependencyNode> retrieveDependencyNode(List<LibraryEntity> libraryEntityList, MavenProjectModel projectModel) {
        List<DependencyNode> dependencyNodeList = new ArrayList<>();
        for (LibraryEntity libraryEntity : libraryEntityList) {
            DependencyNode dependencyNode = getDependencyNodeInTree(projectModel.getRootModule(), libraryEntity);
            if (dependencyNode != null) {
                dependencyNodeList.add(dependencyNode);
            } else {
                throw new RuntimeException(
                        String.format(
                                "Failed to resolve dependency node for library %s:%s:%s in the project dependency tree.",
                                libraryEntity.getGroupId(),
                                libraryEntity.getArtifactId(),
                                libraryEntity.getVersion()
                        )
                );
            }
        }
        return dependencyNodeList;
    }

    private DependencyNode getDependencyNodeInTree(MavenModule module, LibraryEntity libraryEntity) {
        if (module.getModulePom()) {
            for (MavenModule subModule : module.getSubModules()) {
                DependencyNode dependencyNode = getDependencyNodeInTree(subModule, libraryEntity);
                if (dependencyNode != null) {
                    return dependencyNode;
                }
            }
        } else {
            SingleMavenProjectTreeResolver treeResolver = module.getTreeResolver();
            DependencyNode treeRootNode = treeResolver.getTreeRootNode();
            return treeRootNode.match(dependencyNode -> Objects.equals(dependencyNode.getGroupId(), libraryEntity.getGroupId())
                    && Objects.equals(dependencyNode.getArtifactId(), libraryEntity.getArtifactId())
                    && (Objects.equals(dependencyNode.getArtifactId(), libraryEntity.getVersion()) || dependencyNode.getVersion().startsWith(libraryEntity.getVersion()) || libraryEntity.getVersion().startsWith(dependencyNode.getVersion())));
        }
        return null;
    }

    public List<String> getLibraryClassNameList() {
        List<String> libraryClassNameList = new ArrayList<>();
        for (List<String> classNameList : libraryClassNameMap.values()) {
            libraryClassNameList.addAll(classNameList);
        }
        return libraryClassNameList;
    }
}
