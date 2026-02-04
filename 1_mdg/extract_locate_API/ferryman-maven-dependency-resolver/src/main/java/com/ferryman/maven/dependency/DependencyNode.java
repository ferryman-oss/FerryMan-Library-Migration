package com.ferryman.maven.dependency;

import cn.hutool.core.util.StrUtil;
import com.ferryman.common.entity.LibraryEntity;

import java.io.File;
import java.util.*;
import java.util.function.Predicate;

public class DependencyNode {
    public static final DependencyNode SELF = new DependencyNode();

    private String groupId;

    private String artifactId;

    private String version;

    private String scope;

    private String moduleName;

    private Set<DependencyNode> childrenNodes;

    private File jarFile;

    private DependencyNode() {

    }

    public DependencyNode(String groupId, String artifactId, String version, String scope, File jarFile, String moduleName) {
        this.groupId = groupId;
        this.artifactId = artifactId;
        this.version = version;
        this.scope = scope;
        this.jarFile = jarFile;
        this.childrenNodes = new HashSet<>();
        this.moduleName = moduleName;
    }

    public DependencyNode match(Predicate<DependencyNode> predicate) {
        if (predicate.test(this)) {
            return this;
        }

        for (DependencyNode child : childrenNodes) {
            DependencyNode found = child.match(predicate);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public LibraryEntity toLibraryEntity() {
        return new LibraryEntity(groupId, artifactId, version);
    }

    public List<DependencyNode> getTransitiveDependencyNode() {
        List<DependencyNode> dependencyNodeList = new ArrayList<>();
        for (DependencyNode childrenNode : childrenNodes) {
            List<DependencyNode> transitiveNodeList = childrenNode.getDependencyNodeWithTransitiveNode();
            dependencyNodeList.addAll(transitiveNodeList);
        }
        return dependencyNodeList;
    }

    public List<DependencyNode> getDependencyNodeWithTransitiveNode() {
        List<DependencyNode> dependencyNodeList = new ArrayList<>();
        dependencyNodeList.add(this);
        for (DependencyNode childrenNode : childrenNodes) {
            List<DependencyNode> transitiveNodeList = childrenNode.getDependencyNodeWithTransitiveNode();
            dependencyNodeList.addAll(transitiveNodeList);
        }
        return dependencyNodeList;
    }

    public List<File> getJarFileWithTransitiveDependency() {
        List<File> jarFileList = new ArrayList<>();
        if (jarFile != null) jarFileList.add(jarFile);
        for (DependencyNode childrenNode : childrenNodes) {
            List<File> jarFileWithTransitiveDependency = childrenNode.getJarFileWithTransitiveDependency();
            jarFileList.addAll(jarFileWithTransitiveDependency);
        }
        return jarFileList;
    }

    public Set<DependencyNode> getChildrenNodes() {
        return childrenNodes;
    }

    public File getJarFile() {
        return jarFile;
    }

    public String getArtifactId() {
        return artifactId;
    }

    public String getGroupId() {
        return groupId;
    }

    public String getScope() {
        return scope;
    }

    public String getVersion() {
        return version;
    }

    public String getModuleName() {
        return moduleName;
    }

    public void addChildNode(DependencyNode node) {
        if (node != null)
            this.childrenNodes.add(node);
    }

    public String getSignature() {
        return getSignature(this.groupId, this.artifactId, this.version);
    }

    public String getShortSignature() {
        return getShortSignature(this.groupId, this.artifactId);
    }

    public static class ShortSignaturePair {
        private String groupId;

        private String artifactId;

        public ShortSignaturePair(String groupId, String artifactId) {
            this.groupId = groupId;
            this.artifactId = artifactId;
        }

        public String getGroupId() {
            return groupId;
        }

        public String getArtifactId() {
            return artifactId;
        }

        public void setArtifactId(String artifactId) {
            this.artifactId = artifactId;
        }

        public void setGroupId(String groupId) {
            this.groupId = groupId;
        }
    }

    public static ShortSignaturePair toShortSignaturePair(String shortSignature) {
        List<String> split = StrUtil.split(shortSignature, ":");
        if (split.size() == 2) {
            return new ShortSignaturePair(split.get(0), split.get(1));
        } else {
            return null;
        }
    }

    public static String getSignature(String groupId, String artifactId, String version) {
        return groupId +
                ':' +
                artifactId +
                ':' +
                version;
    }

    public static String getShortSignature(String groupId, String artifactId) {
        return groupId +
                ':' +
                artifactId;
    }

    public void printDependencyTree() {
        printDependencyTree(this, "");
    }

    private void printDependencyTree(DependencyNode node, String prefix) {
        System.out.println(prefix + "- " + node.getSignature());
        for (DependencyNode childNode : node.getChildrenNodes()) {
            printDependencyTree(childNode, prefix + "  ");
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DependencyNode that = (DependencyNode) o;
        return Objects.equals(groupId, that.groupId) && Objects.equals(artifactId, that.artifactId)
                && Objects.equals(version, that.version);
    }

    @Override
    public int hashCode() {
        return Objects.hash(groupId, artifactId, version);
    }

    @Override
    public String toString() {
        return getSignature();
    }
}
