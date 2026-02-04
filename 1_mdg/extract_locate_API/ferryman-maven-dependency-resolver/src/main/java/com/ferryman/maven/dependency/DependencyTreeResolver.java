package com.ferryman.maven.dependency;


import com.ferryman.maven.dependency.property.DependencyProperty;

import java.io.File;
import java.util.List;
import java.util.Map;

public abstract class DependencyTreeResolver {

    public abstract Map<String, String> getDependencyVersionMap();

    public abstract List<File> getDependencyJars();

    public abstract String getArtifactId();

    public abstract String getGroupId();

    public abstract String getVersion();

    public abstract DependencyNode getParentDependency(DependencyNode dependencyNode);

    public abstract DependencyNode getTreeRootNode();

    public abstract boolean packageProject();

    public abstract DependencyProperty getDependencyProperty();

    public abstract String getModuleName();
}
