package com.ferryman.library.collection;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.resource.ClassPathResource;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

@Slf4j
public class SingleLibraryKnowledgeCollector {

    private static final String PROPERTY_FILE_NAME = "download-library.properties";

    private static final String KNOWLEDGE_DIRECTORY_PATH;

    private final String groupId;

    private final String artifactId;

    private final String version;

    static {
        InputStream stream = new ClassPathResource(PROPERTY_FILE_NAME).getStream();
        try {
            Properties properties = new Properties();
            properties.load(stream);
            KNOWLEDGE_DIRECTORY_PATH = (String) properties.get("config.knowledge-root-path");
        } catch (IOException e) {
            log.error("ConfigPropertyInitError: ", e);
            throw new RuntimeException(e);
        }
    }

    public SingleLibraryKnowledgeCollector(String groupId, String artifactId, String version) {
        this.groupId = groupId;
        this.artifactId = artifactId;
        this.version = version;
    }

    public void collect() {
        KnowledgeCollectionTask collectionTask = new KnowledgeCollectionTask(FileUtil.file(KNOWLEDGE_DIRECTORY_PATH), groupId, artifactId, version);
        collectionTask.collect();
    }

    public void collect(File libraryRootDir) {
        KnowledgeCollectionTask collectionTask = new KnowledgeCollectionTask(libraryRootDir, groupId, artifactId, version);
        collectionTask.collect();
    }


    public static void main(String[] args) {
        SingleLibraryKnowledgeCollector collector = new SingleLibraryKnowledgeCollector("com.fasterxml.jackson.core", "jackson-databind", "2.11.4");
        collector.collect();
        log.info("✅ Collection Finish");
    }
}
