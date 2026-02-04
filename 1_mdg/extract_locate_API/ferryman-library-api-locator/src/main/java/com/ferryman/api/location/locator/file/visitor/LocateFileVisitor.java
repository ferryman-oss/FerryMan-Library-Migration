package com.ferryman.api.location.locator.file.visitor;

import com.ferryman.common.util.ClassUtil;
import lombok.Getter;
import org.eclipse.jdt.core.dom.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class LocateFileVisitor extends ASTVisitor {

    @Getter
    private boolean useTargetLibrary;

    private final Set<String> libraryClassNameSet;

    public LocateFileVisitor(List<String> libraryClassNameList) {
        this.useTargetLibrary = false;
        this.libraryClassNameSet = new HashSet<>(libraryClassNameList);
    }

    @Override
    public boolean visit(ImportDeclaration node) {
        if (useTargetLibrary) return super.visit(node);

        String qualifiedName = node.getName().getFullyQualifiedName();
        if (isLibraryClassName(qualifiedName)) {
            useTargetLibrary = true;
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(SimpleType node) {
        if (useTargetLibrary) return super.visit(node);

        ITypeBinding typeBinding = node.resolveBinding();
        if (typeBinding != null) {
            String qualifiedName = typeBinding.getQualifiedName();
            if (isLibraryClassName(qualifiedName)) {
                useTargetLibrary = true;
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(QualifiedType node) {
        if (useTargetLibrary) return super.visit(node);

        ITypeBinding typeBinding = node.resolveBinding();
        if (typeBinding != null) {
            String qualifiedName = typeBinding.getQualifiedName();
            if (isLibraryClassName(qualifiedName)) {
                useTargetLibrary = true;
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(VariableDeclarationFragment node) {
        if (useTargetLibrary) return super.visit(node);
        
        IVariableBinding vb = node.resolveBinding();
        if (vb != null) {
            ITypeBinding tb = vb.getType();
            if (tb != null) {
                String qualifiedName = tb.getQualifiedName();
                if (isLibraryClassName(qualifiedName)) {
                    useTargetLibrary = true;
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(FieldDeclaration node) {
        if (useTargetLibrary) return super.visit(node);

        ITypeBinding tb = node.getType().resolveBinding();
        if (tb != null) {
            String qualifiedName = tb.getQualifiedName();
            if (isLibraryClassName(qualifiedName)) {
                useTargetLibrary = true;
            }
        }
        return super.visit(node);
    }

    private boolean isLibraryClassName(String actualClassName) {
        actualClassName = ClassUtil.removeGenericType(actualClassName);

        if (libraryClassNameSet.contains(actualClassName)) return true;
        for (String targetClassName : libraryClassNameSet) {
            if (ClassUtil.isPrefix(actualClassName, targetClassName)) return true;
        }

        if (ClassUtil.isStaticImportName(actualClassName)) {
            actualClassName = ClassUtil.removeLastClassName(actualClassName);
            if (libraryClassNameSet.contains(actualClassName)) return true;
            for (String targetClassName : libraryClassNameSet) {
                if (ClassUtil.isPrefix(actualClassName, targetClassName)) return true;
            }
        }

        return false;
    }
}
