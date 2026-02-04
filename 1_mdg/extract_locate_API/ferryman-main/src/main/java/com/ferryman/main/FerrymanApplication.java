package com.ferryman.main;

import cn.hutool.core.io.FileUtil;
import com.ferryman.common.input.InputContext;
import com.ferryman.common.input.InputProjectContext;
import org.apache.commons.cli.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Component
@EnableScheduling
@EnableConfigurationProperties
@ConfigurationPropertiesScan
@SpringBootApplication
public class FerrymanApplication {
    private static final String PROJECT_ROOT_DIR_KEY = "p";
    private static final Logger log = LoggerFactory.getLogger(FerrymanApplication.class);

    public static void main(String[] args) throws Exception {
        SpringApplication.run(FerrymanApplication.class, args);
        InputContext inputContext = parseArgs(args);
        Ferryman.processProject(inputContext);
        System.out.println("SuccessExtraction.");
    }

    private static InputContext parseArgs(String[] args) {
        log.info("The input args: {}", Arrays.toString(args));
        Options options = new Options();
        options.addOption(new Option(PROJECT_ROOT_DIR_KEY, true, "Specify the project root directory (e.g., /path/to/my-project)"));

        CommandLineParser parser = new DefaultParser();
        CommandLine commandLine = null;
        try {
            commandLine = parser.parse(options, args);
        } catch (ParseException e) {
            HelpFormatter formatter = new HelpFormatter();
            formatter.printHelp("java -jar project-cli-1.0-SNAPSHOT.jar -p <project directory>", options);
            System.exit(1);
        }

        InputContext inputContext = new InputContext();
        String projectPath = commandLine.getOptionValue(PROJECT_ROOT_DIR_KEY);

        inputContext.setProjectPath(projectPath);
        InputProjectContext inputProjectContext = new InputProjectContext(FileUtil.file(projectPath));
        inputContext.setInputProjectContext(inputProjectContext);
        return inputContext;
    }
}