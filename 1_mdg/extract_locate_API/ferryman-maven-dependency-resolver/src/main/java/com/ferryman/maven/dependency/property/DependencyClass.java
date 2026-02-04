package com.ferryman.maven.dependency.property;

import com.ferryman.common.util.ClassUtil;
import lombok.Getter;

@Getter
public class DependencyClass {

    private final String qualifiedName; // The fully qualified name of the class
    private final String packageName; // The package name of the class

    public DependencyClass(String packageName, String signature) {
        this.packageName = packageName;
        this.qualifiedName = signature;
    }

    public boolean equals(String className) {
        if (className == null || qualifiedName == null) return false;

        if (className.equals(this.qualifiedName)) {
            return true;
        }

        if (className.equals(ClassUtil.getSimpleClassName(this.qualifiedName))) {
            return true;
        }

        if (ClassUtil.isPrefix(className, this.qualifiedName)) {
            return true;
        }
        return false;
    }
}
