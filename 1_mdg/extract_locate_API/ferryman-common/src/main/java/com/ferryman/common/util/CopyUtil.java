package com.ferryman.common.util;

import cn.hutool.core.io.FileUtil;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CopyUtil {

    private static final Integer MAX_THREAD = 50;

    public static void batchCopy(List<File> jarFileList, File targetCopyDir) {
        FileUtil.mkdir(targetCopyDir);
        if (jarFileList == null || jarFileList.isEmpty()) return;

        ExecutorService executorService = Executors.newFixedThreadPool(Math.min(jarFileList.size(), MAX_THREAD));
        try {
            for (File file : jarFileList) {
                executorService.submit(() -> {
                    try {
                        File targetFile = new File(targetCopyDir, file.getName());
                        FileUtil.copy(file, targetFile, true);
                    } catch (Exception ignored) {
                        System.out.println(ignored);
                    }
                });
            }
        } finally {
            executorService.shutdown();
        }
    }
}
