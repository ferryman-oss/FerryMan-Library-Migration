package com.ferryman.code.qualify.visitor;

import com.ferryman.common.util.ClassUtil;
import lombok.Getter;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

/**
 * RemoveImportStatementVisitor is designed to remove all import statements from the specified library
 */
public class RemoveImportStatementVisitor extends ASTVisitor {
    private final ASTRewrite fileRewrite;
    private final CompilationUnit codeFileAST;
    private final List<String> qualifiedNameList;
    @Getter
    private final List<ImportDeclaration> removedImportDeclarationList;

    public RemoveImportStatementVisitor(ASTRewrite fileRewrite, CompilationUnit codeFileAST, List<String> qualifiedNameList) {
        this.fileRewrite = fileRewrite;
        this.codeFileAST = codeFileAST;
        this.qualifiedNameList = qualifiedNameList;
        this.removedImportDeclarationList = new ArrayList<>();
    }

    @Override
    public boolean visit(ImportDeclaration node) {
        if (checkImportStatement(node)) {
            removedImportDeclarationList.add(node);
            ListRewrite listRewrite = fileRewrite.getListRewrite(codeFileAST, CompilationUnit.IMPORTS_PROPERTY);
            listRewrite.remove(node, null);
        }
        return super.visit(node);
    }

    private boolean checkImportStatement(ImportDeclaration importDeclaration) {
        String qualifiedName = importDeclaration.getName().getFullyQualifiedName();

        if (importDeclaration.isOnDemand()) {
            for (String targetQualifiedName : qualifiedNameList) {
                if (ClassUtil.isPrefix(qualifiedName, targetQualifiedName)) {
                    return true;
                }
            }
        }

        if (importDeclaration.isStatic()) {
            String name = qualifiedName;
            // remove the suffix
            for (int i = 0; i < 2; i++) {
                name = ClassUtil.removeLastClassName(name);
                if (qualifiedNameList.contains(name)) {
                    return true;
                }
            }
        }

        return qualifiedNameList.contains(qualifiedName);
    }
}
