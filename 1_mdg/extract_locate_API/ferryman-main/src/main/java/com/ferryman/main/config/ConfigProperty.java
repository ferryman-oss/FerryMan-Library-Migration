package com.ferryman.main.config;

import cn.hutool.core.io.resource.ClassPathResource;
import com.ferryman.common.config.GlobalConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

@Component
public class ConfigProperty {

    private static final Logger log = LoggerFactory.getLogger(ConfigProperty.class);

    private String llmAccessToken;

    private String fixSpaceDirPath;

    private String libraryDatabasePath;

    private Integer maxRetryCount;

    public ConfigProperty() {
        InputStream configInputStream = new ClassPathResource(GlobalConfig.CONFIGURATION_FILE_NAME).getStream();
        Properties properties = new Properties();
        try {
            properties.load(configInputStream);
            llmAccessToken = (String) properties.get("config.llm.api-key");
            fixSpaceDirPath = (String) properties.get("config.fix-space-dir");
            libraryDatabasePath = (String) properties.get("config.library-database-path");
            maxRetryCount = Integer.parseInt((String) properties.get("config.llm.max-retry-count"));
        } catch (IOException e) {
            log.error("ConfigPropertyInitError: ", e);
        }
    }

    public void setLLMAccessToken(String llmAccessToken) {
        this.llmAccessToken = llmAccessToken;
    }

    public void setFixSpaceDirPath(String fixSpaceDirPath) {
        this.fixSpaceDirPath = fixSpaceDirPath;
    }

    public void setLibraryDatabasePath(String libraryDatabasePath) {
        this.libraryDatabasePath = libraryDatabasePath;
    }

    public void setMaxRetryCount(Integer maxRetryCount) {
        this.maxRetryCount = maxRetryCount;
    }

    public String getLLMAccessToken() {
        return llmAccessToken;
    }

    public String getFixSpaceDirPath() {
        return fixSpaceDirPath;
    }

    public String getLibraryDatabasePath() {
        return libraryDatabasePath;
    }

    public Integer getMaxRetryCount() {
        return maxRetryCount;
    }
}
