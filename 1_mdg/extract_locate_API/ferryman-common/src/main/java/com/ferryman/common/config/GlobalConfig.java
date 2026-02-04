package com.ferryman.common.config;

import cn.hutool.core.io.FileUtil;

import java.io.File;

public class GlobalConfig {
    public static final String CacheDirName = "__cache";
    public static final File DefaultFixSpace = FileUtil.file(System.getProperty("user.dir") + File.separator + "fixspace");
    public static final String EXEC_TIME_FILE_NAME = "exec_time.json";
    public static final String CONFIGURATION_FILE_NAME = "application.properties";
    public static final String INVOLVED_FILE_LIST = "target_file.json";
    public static final String API_CALL_SITE_LIST_FILE = "api_call_site.json";
    public static final String MIGRATED_API_LIST_FILE = "migrated_api_list.json";
    public static final String LIBRARY_LIST_FILE = "used_library_list.json";
    public static final String BEFORE_MIGRATION_DEPENDENCY_TREE_FILE_NAME = "target" + File.separator + "before-migration" + File.separator + "dependency-tree.txt";
    public static final String AFTER_MIGRATION_DEPENDENCY_TREE_FILE_NAME = "target" + File.separator + "after-migration" + File.separator + "dependency-tree.txt";
    public static final String BEFORE_MIGRATION_CLASSPATH_FILE_NAME = "target" + File.separator + "before-migration" + File.separator + "classpath.txt";
    public static final String AFTER_MIGRATION_CLASSPATH_FILE_NAME = "target" + File.separator + "after-migration" + File.separator + "classpath.txt";
}
