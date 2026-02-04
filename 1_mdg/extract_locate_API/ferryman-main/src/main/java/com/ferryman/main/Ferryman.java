package com.ferryman.main;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileWriter;
import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.json.JSONUtil;
import com.ferryman.api.extraction.ApiExtractor;
import com.ferryman.api.extraction.entity.ExtractLibraryApiTask;
import com.ferryman.api.extraction.entity.LibraryApiResult;
import com.ferryman.api.location.locator.ApiLevelLocateResult;
import com.ferryman.api.location.locator.ApiLevelLocator;
import com.ferryman.api.location.locator.FileLevelLocateResult;
import com.ferryman.api.location.locator.FileLevelLocator;
import com.ferryman.api.location.locator.api.ApiCallSitePoint;
import com.ferryman.api.location.locator.api.PerFileApiCallSiteLocateResult;
import com.ferryman.api.location.locator.file.InvolvedCodeFile;
import com.ferryman.common.config.GlobalConfig;
import com.ferryman.common.entity.LibraryEntity;
import com.ferryman.common.input.InputContext;
import com.ferryman.common.input.InputProjectContext;
import com.ferryman.library.database.LibraryDatabaseManager;
import com.ferryman.main.config.ConfigProperty;
import com.ferryman.maven.dependency.DependencyNode;
import com.ferryman.maven.dependency.module.MavenProjectModel;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.*;

import static com.ferryman.common.config.GlobalConfig.*;

@Component
@Import(cn.hutool.extra.spring.SpringUtil.class)
@ComponentScan(basePackages = {"cn.hutool.extra.spring"})
public class Ferryman {
    public static void processProject(InputContext inputContext) throws Exception {
        InputProjectContext inputProjectContext = inputContext.getInputProjectContext();

        long startTime = System.currentTimeMillis();

        inputProjectContext.writeOldPOMFile();
        MavenProjectModel oldProjectModel = new MavenProjectModel(inputProjectContext.getProjectRootDir(),
                BEFORE_MIGRATION_CLASSPATH_FILE_NAME, BEFORE_MIGRATION_DEPENDENCY_TREE_FILE_NAME);

        inputProjectContext.writeNewPOMFile();
        MavenProjectModel newProjectModel = new MavenProjectModel(inputProjectContext.getProjectRootDir(),
                AFTER_MIGRATION_CLASSPATH_FILE_NAME, AFTER_MIGRATION_DEPENDENCY_TREE_FILE_NAME);

        // locate the file contains the usage of API in the original library
        FileLevelLocateResult fileLevelLocateResult = locateFileAndSave(inputContext, oldProjectModel, newProjectModel);

        // extract the all APIs in the target library (direct dependencies)
        LibraryApiResult libraryApiResult = extractTargetLibraryApiAndSave(inputContext, fileLevelLocateResult.getTargetLibraryNodeList());

        // locate the api cluster in the previous located java code file
        ApiLevelLocateResult apiLevelLocateResult = locateAPIAndSave(inputContext, oldProjectModel, fileLevelLocateResult);

        // extract the library signature contains these located api (save originally used library)
        saveLibrary(inputContext, apiLevelLocateResult);

        // save time
        long endTime = System.currentTimeMillis();
        double execTime = 1.0 * (endTime - startTime) / 1000.0;
        File execTimeFile = FileUtil.file(inputContext.getProjectPath(), GlobalConfig.CacheDirName, EXEC_TIME_FILE_NAME);
        new FileWriter(execTimeFile).write(JSONUtil.toJsonStr(Map.of("execTime", execTime)));
    }

    private static LibraryApiResult extractTargetLibraryApiAndSave(InputContext inputContext, List<DependencyNode> targetLibraryNodeList) {
        // prepare the target api extraction environment
        Map<LibraryEntity, List<File>> envMap = prepareTargetApiExtractionEnv(targetLibraryNodeList);

        InputProjectContext inputProjectContext = inputContext.getInputProjectContext();
        List<LibraryEntity> targetLibraryList = inputProjectContext.getTargetLibraryList();
        String libraryDatabasePath = SpringUtil.getBean(ConfigProperty.class).getLibraryDatabasePath();
        LibraryDatabaseManager libraryDatabaseManager = new LibraryDatabaseManager(libraryDatabasePath);

        List<ExtractLibraryApiTask> extractLibraryApiTaskArrayList = new ArrayList<>();
        File targetApiListFile = FileUtil.file(inputContext.getProjectPath(), GlobalConfig.CacheDirName, MIGRATED_API_LIST_FILE);

        for (LibraryEntity libraryEntity : targetLibraryList) {
            String groupId = libraryEntity.getGroupId();
            String artifactId = libraryEntity.getArtifactId();
            String version = libraryEntity.getVersion();
            File librarySourceDir = libraryDatabaseManager.getLibrarySourceDir(groupId, artifactId, version);
            if (!FileUtil.isDirectory(librarySourceDir)) {
                libraryDatabaseManager.downloadLibrary(groupId, artifactId, version);
            }

            if (FileUtil.isDirectory(librarySourceDir)) {
                // Get dependency source directories from envMap
                List<File> dependencySourceDirs = envMap.getOrDefault(libraryEntity, new ArrayList<>());
                ExtractLibraryApiTask extractLibraryApiTask = new ExtractLibraryApiTask(groupId, artifactId, version,
                        librarySourceDir, targetApiListFile, dependencySourceDirs);
                extractLibraryApiTaskArrayList.add(extractLibraryApiTask);
            } else {
                throw new IllegalArgumentException("library source directory must exist: " + "<" + groupId + ":" + artifactId + ":" + version + ">");
            }
        }
        LibraryApiResult apiResult = ApiExtractor.extractLibraryApi(extractLibraryApiTaskArrayList);

        new FileWriter(targetApiListFile).write(JSONUtil.toJsonPrettyStr(apiResult));
        return apiResult;
    }

    /**
     *         target libraries     API    
     *
     * @return     library entity               library   source code directory
     */
    private static Map<LibraryEntity, List<File>> prepareTargetApiExtractionEnv(List<DependencyNode> targetLibraryNodeList) {
        String libraryDatabasePath = SpringUtil.getBean(ConfigProperty.class).getLibraryDatabasePath();
        LibraryDatabaseManager libraryDatabaseManager = new LibraryDatabaseManager(libraryDatabasePath);
        Set<LibraryEntity> needDownloadLibrarySet = new HashSet<>();


        Map<LibraryEntity, List<File>> envMap = new HashMap<>();
        for (DependencyNode targetLibraryNode : targetLibraryNodeList) {
            LibraryEntity libraryEntity = targetLibraryNode.toLibraryEntity();
            List<File> fileList = new ArrayList<>();
            List<DependencyNode> transitiveDependencyNodeList = targetLibraryNode.getTransitiveDependencyNode();
            for (DependencyNode transitiveDependencyNode : transitiveDependencyNodeList) {
                LibraryEntity transitiveLibraryEntity = transitiveDependencyNode.toLibraryEntity();
                File librarySourceDir = libraryDatabaseManager.getLibrarySourceDir(transitiveLibraryEntity.getGroupId(), transitiveLibraryEntity.getArtifactId(), transitiveLibraryEntity.getVersion());
                if (!FileUtil.exist(librarySourceDir)) {
                    needDownloadLibrarySet.add(transitiveLibraryEntity);
                }
                fileList.add(librarySourceDir);
            }
            envMap.put(libraryEntity, fileList);
        }

        libraryDatabaseManager.batchDownloadLibrary(needDownloadLibrarySet.stream().toList());

        return envMap;
    }

    private static FileLevelLocateResult locateFileAndSave(InputContext inputContext, MavenProjectModel oldProjectModel,
                                                           MavenProjectModel newProjectModel) {
        InputProjectContext inputProjectContext = inputContext.getInputProjectContext();
        FileLevelLocateResult fileLevelLocateResult = FileLevelLocator.locate(oldProjectModel, newProjectModel,
                inputProjectContext.getJdkVersion(), inputProjectContext.getOriginalLibraryList(),
                inputProjectContext.getTargetLibraryList());

        List<String> affectedFilePath = new ArrayList<>();
        for (InvolvedCodeFile involvedCodeFile : fileLevelLocateResult.getInvolvedCodeFileList()) {
            String codeFilePath = involvedCodeFile.getCodeFilePath();
            String subPath = FileUtil.subPath(inputContext.getProjectPath(), codeFilePath);
            affectedFilePath.add(subPath);
        }
        File involvedCodeFileOutputPath = FileUtil.file(inputContext.getProjectPath(), GlobalConfig.CacheDirName, INVOLVED_FILE_LIST);
        new FileWriter(involvedCodeFileOutputPath).write(JSONUtil.toJsonPrettyStr(affectedFilePath));
        return fileLevelLocateResult;
    }

    private static ApiLevelLocateResult locateAPIAndSave(InputContext inputContext, MavenProjectModel projectModel,
                                                         FileLevelLocateResult fileLevelLocateResult) {
        InputProjectContext inputProjectContext = inputContext.getInputProjectContext();
        List<File> sourceFileList = fileLevelLocateResult.getInvolvedCodeFileList().stream().map(InvolvedCodeFile::getCodeFile).toList();
        Map<String, List<String>> libraryClassNameMap = fileLevelLocateResult.getLibraryClassNameMap();
        ApiLevelLocateResult apiLevelLocateResult = ApiLevelLocator.locate(projectModel, sourceFileList,
                inputProjectContext.getJdkVersion(), libraryClassNameMap);

        Map<String, List<ApiCallSitePoint>> apiCallSitePointPerFileMap = new HashMap<>();
        for (File file : sourceFileList) {
            String subPath = FileUtil.subPath(inputContext.getProjectPath(), file);
            List<ApiCallSitePoint> apiCallSitePointList = apiLevelLocateResult.getApiCallSitePointInFile(file.getAbsolutePath());
            apiCallSitePointPerFileMap.put(subPath, apiCallSitePointList);
        }
        File apiCallSiteOutputPath = FileUtil.file(inputContext.getProjectPath(), GlobalConfig.CacheDirName, API_CALL_SITE_LIST_FILE);
        new FileWriter(apiCallSiteOutputPath).write(JSONUtil.toJsonPrettyStr(apiCallSitePointPerFileMap));
        return apiLevelLocateResult;
    }

    private static void saveLibrary(InputContext inputContext, ApiLevelLocateResult apiLevelLocateResult) {
        Map<String, PerFileApiCallSiteLocateResult> perFileApiCallSiteLocateResult = apiLevelLocateResult.getPerFileApiCallSiteLocateResultMap();
        Set<String> libraryNameSet = new HashSet<>();
        for (PerFileApiCallSiteLocateResult apiCallSiteLocateResult : perFileApiCallSiteLocateResult.values()) {
            List<ApiCallSitePoint> apiCallSitePointList = apiCallSiteLocateResult.getApiCallSitePointList();
            for (ApiCallSitePoint apiCallSitePoint : apiCallSitePointList) {
                if (apiCallSitePoint.getApiSignature().getBelongedLibrary() != null) {
                    libraryNameSet.add(apiCallSitePoint.getApiSignature().getBelongedLibrary());
                }
            }
        }
        File libraryListFilePath = FileUtil.file(inputContext.getProjectPath(), GlobalConfig.CacheDirName, LIBRARY_LIST_FILE);
        new FileWriter(libraryListFilePath).write(JSONUtil.toJsonPrettyStr(libraryNameSet));
    }
}
