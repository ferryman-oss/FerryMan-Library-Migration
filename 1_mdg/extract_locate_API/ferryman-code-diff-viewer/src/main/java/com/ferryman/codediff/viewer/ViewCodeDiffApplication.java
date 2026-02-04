package com.ferryman.codediff.viewer;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileReader;
import com.github.difflib.algorithm.DiffException;
import org.apache.commons.cli.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ViewCodeDiffApplication {
    private static final String ORIGINAL_FILE_LIST_KEY = "original_file_list";
    private static final String FIX_FILE_LIST_KEY = "fix_file_list";
    private static final String OUTPUT_PATH_KEY = "html";

    public static void main(String[] args) throws DiffException, IOException {
        Options options = new Options();

        Option originalFileListOpt = Option.builder("o")
                .longOpt(ORIGINAL_FILE_LIST_KEY)
                .desc("List of absolute original file path. e.g.: -l path1,path2,path3 or -l path1 -l path2 -l path3")
                .hasArgs()
                .required()
                .valueSeparator(',')
                .build();

        options.addOption(originalFileListOpt);

        Option fixFileListOpt = Option.builder("f")
                .longOpt(FIX_FILE_LIST_KEY)
                .desc("List of absolute fix file path. e.g.: -l path1,path2,path3 or -l path1 -l path2 -l path3")
                .hasArgs()
                .required()
                .valueSeparator(',')
                .build();
        options.addOption(fixFileListOpt);

        Option outputPathOpt = Option.builder("h")
                .longOpt(OUTPUT_PATH_KEY)
                .desc("Output path of the code diff file, e.g. -h path1")
                .hasArg()
                .required()
                .build();
        options.addOption(outputPathOpt);

        CommandLineParser parser = new DefaultParser();
        HelpFormatter help = new HelpFormatter();

        List<String> originalFileList = null;
        List<String> fixFileList = null;
        String outputFilePath = null;
        try {
            CommandLine cmd = parser.parse(options, args);

            String[] originalFileArray = cmd.getOptionValues(ORIGINAL_FILE_LIST_KEY);
            originalFileList = (originalFileArray == null)
                    ? Collections.emptyList()
                    : Arrays.stream(originalFileArray)
                    .filter(s -> s != null && !s.trim().isEmpty())
                    .map(String::trim).toList();

            String[] fixFileArray = cmd.getOptionValues(FIX_FILE_LIST_KEY);
            fixFileList = (fixFileArray == null)
                    ? Collections.emptyList()
                    : Arrays.stream(fixFileArray)
                    .filter(s -> s != null && !s.trim().isEmpty())
                    .map(String::trim).toList();

            outputFilePath = cmd.getOptionValue(OUTPUT_PATH_KEY);
        } catch (ParseException e) {
            help.printHelp("Parse Error", options);
            System.exit(1);
        }

        if (originalFileList.size() != fixFileList.size()) {
            throw new IllegalArgumentException("");
        }

        List<CodeFileDiff> codeFileDiffList = new ArrayList<>();
        for (int i = 0; i < originalFileList.size(); i++) {
            String originalFilePath = originalFileList.get(i);
            String fixFilePath = fixFileList.get(i);
            String originalCode = new FileReader(originalFilePath).readString();
            String fixCode = new FileReader(fixFilePath).readString();
            CodeFileDiff codeFileDiff = new CodeFileDiff(originalFilePath, originalCode, fixCode);
            codeFileDiffList.add(codeFileDiff);
        }
        CodeDiffPageGenerator.generateDiffPage(codeFileDiffList, FileUtil.file(outputFilePath));
        System.exit(0);
    }
}
