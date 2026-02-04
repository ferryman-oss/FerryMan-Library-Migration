package com.ferryman.code.qualify.visitor;

import com.ferryman.common.util.ClassUtil;
import org.eclipse.jdt.core.dom.*;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.List;

/**
 * ChangeQualifiedNameVisitor is designed to replace all targeted references to the type with the qualified type name.
 */
public class ChangeQualifiedNameVisitor extends ASTVisitor {
    private final ASTRewrite fileRewrite;
    private final CompilationUnit codeFileAST;
    private final List<String> qualifiedNameList;

    public ChangeQualifiedNameVisitor(ASTRewrite fileRewrite, CompilationUnit codeFileAST, List<String> qualifiedNameList) {
        this.fileRewrite = fileRewrite;
        this.codeFileAST = codeFileAST;
        this.qualifiedNameList = qualifiedNameList;
    }

    @Override
    public boolean visit(SimpleType node) {
        ITypeBinding typeBinding = node.resolveBinding();
        if (typeBinding != null) {
            String qualifiedName = typeBinding.getQualifiedName();
            if (checkTypeName(qualifiedName)) {
                AST ast = codeFileAST.getAST();
                Name newName = ast.newName(qualifiedName);
                SimpleType replacement = ast.newSimpleType(newName);
                fileRewrite.replace(node, replacement, null);
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(ClassInstanceCreation node) {
        Type type = node.getType();
        if (type instanceof SimpleType) {
            // has done it
        } else {
            // rarely needed, but just in case
            ITypeBinding bind = node.getType().resolveBinding();
            if (bind != null) {
                String qualifiedName = bind.getQualifiedName();
                if (checkTypeName(qualifiedName)) {
                    AST ast = codeFileAST.getAST();
                    Name newName = ast.newName(qualifiedName);
                    SimpleType replacement = ast.newSimpleType(newName);
                    fileRewrite.replace(type, replacement, null);
                }
            }
        }
        return super.visit(node);
    }

    private boolean checkTypeName(String typeName) {
        String cleanedTypeName = ClassUtil.removeGenericType(typeName);
        return qualifiedNameList.contains(cleanedTypeName);
    }
}
