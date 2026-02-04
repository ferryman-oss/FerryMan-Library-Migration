package com.ferryman.codediff.viewer;

import com.ferryman.codediff.viewer.page.HtmlPage;
import com.ferryman.codediff.viewer.page.ModifiedCodeFile;
import com.github.difflib.algorithm.DiffException;

import org.apache.velocity.Template;
import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.Velocity;
import org.apache.velocity.tools.generic.EscapeTool;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public class CodeDiffPageGenerator {

    public static File generateDiffPage(List<CodeFileDiff> codeFileDiffList, File outputFile) throws DiffException, IOException {
        VelocityContext velocityContext = createPage(codeFileDiffList);
        // Retrieve template
        Template template = Velocity.getTemplate("report.vm", "utf-8");

        // Create output Writer
        FileWriter fileWriter = null;
        try {
            fileWriter = new FileWriter(outputFile);
            // Render template
            template.merge(velocityContext, fileWriter);
        } finally {
            if (fileWriter != null) {
                fileWriter.flush();
                fileWriter.close();
            }
        }
        return outputFile;
    }

    private static HtmlPage getHtmlPage(List<CodeFileDiff> codeFileDiffList) throws DiffException {
        HtmlPage htmlPage = new HtmlPage();
        List<ModifiedCodeFile> modifiedCodeFileList = new ArrayList<>();

        for (CodeFileDiff codeFileDiff : codeFileDiffList) {
            ModifiedCodeFile modifiedCodeFile = new ModifiedCodeFile();
            modifiedCodeFile.setCodeFilePath(codeFileDiff.getCodeFilePath());

            // get code diff string
            CodeDiffAnalyzer codeDiffAnalyzer = new CodeDiffAnalyzer(codeFileDiff.getPreviousCode(), codeFileDiff.getPosteriorCode(), codeFileDiff.getCodeFilePath());
            modifiedCodeFile.setCodeDiffStr(codeDiffAnalyzer.getDiffString());
            modifiedCodeFileList.add(modifiedCodeFile);
        }
        htmlPage.setModifiedCodeFileList(modifiedCodeFileList);
        return htmlPage;
    }

    private static VelocityContext createPage(List<CodeFileDiff> codeFileDiffList) throws DiffException {
        // init
        Properties properties = new Properties();
        properties.put("resource.loader.file.class", "org.apache.velocity.runtime.resource.loader.ClasspathResourceLoader");
        Velocity.init(properties);

        // Create `Velocity` context
        VelocityContext velocityContext = new VelocityContext();
        velocityContext.put("esc", new EscapeTool());

        // Set data
        velocityContext.put("title", "Fix Report");

        HtmlPage htmlPage = getHtmlPage(codeFileDiffList);
        velocityContext.put("context", htmlPage);

        return velocityContext;
    }
}
