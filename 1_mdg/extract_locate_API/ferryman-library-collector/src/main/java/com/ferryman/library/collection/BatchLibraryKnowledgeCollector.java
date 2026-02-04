package com.ferryman.library.collection;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.resource.ClassPathResource;
import com.ferryman.common.entity.LibraryEntity;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@Slf4j
public class BatchLibraryKnowledgeCollector {
    private static final String PROPERTY_FILE_NAME = "download-library.properties";

    private static final Integer THREAD_NUMBER = 80;

    private static final String KNOWLEDGE_DIRECTORY_PATH;

    private final List<LibraryEntity> libraryEntityList;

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

    public BatchLibraryKnowledgeCollector(List<LibraryEntity> libraryEntityList) {
        this.libraryEntityList = libraryEntityList;
    }

    public void collect() {
        collect(FileUtil.file(KNOWLEDGE_DIRECTORY_PATH));
    }

    public void collect(File libraryRootDir) {
        List<KnowledgeCollectionTask> collectionTaskList = new ArrayList<>();

        for (LibraryEntity libraryEntity : libraryEntityList) {
            KnowledgeCollectionTask collectionTask = new KnowledgeCollectionTask(libraryRootDir, libraryEntity.getGroupId(), libraryEntity.getArtifactId(), libraryEntity.getVersion());
            collectionTaskList.add(collectionTask);
        }

        // Create thread pool with available processors
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_NUMBER);

        try {
            // Submit all tasks
            List<Future<?>> futures = new ArrayList<>();
            for (KnowledgeCollectionTask knowledgeCollectionTask : collectionTaskList) {
                Future<?> future = executor.submit(knowledgeCollectionTask::collect);
                futures.add(future);
            }

            // Wait for all tasks to complete
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (InterruptedException | ExecutionException ignored) {
                }
            }
        } finally {
            executor.shutdown();
        }
    }


}
