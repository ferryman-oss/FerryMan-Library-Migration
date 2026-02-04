package com.ferryman.api.extraction;

import cn.hutool.core.io.FileUtil;
import com.ferryman.api.extraction.entity.ExtractLibraryApiTask;
import com.ferryman.api.extraction.entity.LibraryApiResult;
import org.apache.commons.cli.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.Arrays;
import java.util.List;

@Component
@EnableScheduling
@EnableConfigurationProperties
@ConfigurationPropertiesScan
@SpringBootApplication
public class ExtractLibraryApiApplication {
    private static final String GROUP_ID_KEY = "g";
    private static final String ARTIFACT_ID_KEY = "a";
    private static final String VERSION_KEY = "v";
    private static final String SOURCE_DIR_KEY = "s";
    private static final String OUTPUT_FILE_KEY = "o";

    private static final Logger log = LoggerFactory.getLogger(ExtractLibraryApiApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(ExtractLibraryApiApplication.class, args);
        ExtractLibraryApiTask extractLibraryApiTask = parseArgs(args);
        LibraryApiResult libraryApiResult = ApiExtractor.extractLibraryApi(List.of(extractLibraryApiTask));
        LibraryApiOutputWriter libraryApiOutputWriter = new LibraryApiOutputWriter(extractLibraryApiTask, libraryApiResult);
        // write the library api to the json file
        libraryApiOutputWriter.writeAllApi();
    }

    private static ExtractLibraryApiTask parseArgs(String[] args) {
        log.info("The input args: {}", Arrays.toString(args));
        Options options = new Options();
        options.addOption(new Option(GROUP_ID_KEY, true, "Group Id of the Library (e.g., com.google.code.gson)"));
        options.addOption(new Option(ARTIFACT_ID_KEY, true, "Artifact Id of the Library (e.g., gson)"));
        options.addOption(new Option(VERSION_KEY, true, "Version of the Library (e.g., 2.8.9)"));
        options.addOption(new Option(SOURCE_DIR_KEY, true, "Source Code Directory of the Library (e.g., /path/to/library/code)"));
        options.addOption(new Option(OUTPUT_FILE_KEY, true, "Output Directory of the Library API List (e.g., /path/to/output/file)"));

        CommandLineParser parser = new DefaultParser();
        CommandLine commandLine = null;
        try {
            commandLine = parser.parse(options, args);
        } catch (ParseException e) {
            HelpFormatter formatter = new HelpFormatter();
            formatter.printHelp("java -jar ferryman-library-api-extractor-1.0-SNAPSHOT.jar -g <library groupId> -a <library artifactId> -v <library version> -s <library source directory> -o <output file path>", options);
            System.exit(1);
        }

        String groupId = commandLine.getOptionValue(GROUP_ID_KEY);
        String artifactId = commandLine.getOptionValue(ARTIFACT_ID_KEY);
        String version = commandLine.getOptionValue(VERSION_KEY);
        if (groupId == null || artifactId == null || version == null) {
            throw new IllegalArgumentException("The input can not be null.");
        }

        File sourceCodeDir = FileUtil.file(commandLine.getOptionValue(SOURCE_DIR_KEY));
        if (!FileUtil.exist(sourceCodeDir)) {
            throw new IllegalArgumentException("The library source directory must exist.");
        }

        File outputFile = FileUtil.file(commandLine.getOptionValue(OUTPUT_FILE_KEY));

        ExtractLibraryApiTask extractLibraryApiTask = new ExtractLibraryApiTask();
        extractLibraryApiTask.setGroupId(groupId);
        extractLibraryApiTask.setArtifactId(artifactId);
        extractLibraryApiTask.setVersion(version);
        extractLibraryApiTask.setSourceCodeDir(sourceCodeDir);
        extractLibraryApiTask.setOutputFile(outputFile);
        return extractLibraryApiTask;
    }

}