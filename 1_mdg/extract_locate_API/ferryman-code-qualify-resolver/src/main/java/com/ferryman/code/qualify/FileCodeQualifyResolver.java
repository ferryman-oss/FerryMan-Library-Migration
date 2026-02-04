package com.ferryman.code.qualify;

import cn.hutool.core.io.file.FileReader;
import cn.hutool.core.io.file.FileWriter;
import com.ferryman.code.qualify.visitor.ChangeQualifiedNameVisitor;
import com.ferryman.code.qualify.visitor.RemoveImportStatementVisitor;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.text.edits.TextEdit;

import java.io.File;
import java.util.List;

public class FileCodeQualifyResolver {
    private final File codeFilePath;
    private final List<String> needToQualifyNameList;
    private final File outputPath;
    private final CompilationUnit codeFileAST;

    public FileCodeQualifyResolver(File codeFilePath, CompilationUnit codeFileAST, List<String> needToQualifyNameList, File outputPath) {
        this.codeFilePath = codeFilePath;
        this.needToQualifyNameList = needToQualifyNameList;
        this.outputPath = outputPath;
        this.codeFileAST = codeFileAST;
    }

    public File qualifyAndOutput() throws BadLocationException {
        AST ast = codeFileAST.getAST();
        ASTRewrite fileRewrite = ASTRewrite.create(ast);
        RemoveImportStatementVisitor removeImportStatementVisitor = new RemoveImportStatementVisitor(fileRewrite, codeFileAST, needToQualifyNameList);
        codeFileAST.accept(removeImportStatementVisitor);
        ChangeQualifiedNameVisitor changeQualifiedNameVisitor = new ChangeQualifiedNameVisitor(fileRewrite, codeFileAST, needToQualifyNameList);
        codeFileAST.accept(changeQualifiedNameVisitor);

        String sourceCode = new FileReader(codeFilePath).readString();
        Document document = new Document(sourceCode);
        TextEdit edits = fileRewrite.rewriteAST(document, null);
        edits.apply(document);
        String newSource = document.get();
        return new FileWriter(outputPath).write(newSource);
    }
}
