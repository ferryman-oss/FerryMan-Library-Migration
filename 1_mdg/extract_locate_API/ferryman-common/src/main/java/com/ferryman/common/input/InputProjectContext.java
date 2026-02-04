package com.ferryman.common.input;

import cn.hutool.core.annotation.Alias;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileReader;
import cn.hutool.core.io.file.FileWriter;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ferryman.common.entity.ChangePOMFileEntity;
import com.ferryman.common.entity.LibraryEntity;
import lombok.Data;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Data
public class InputProjectContext {
    private static final String METADATA_FILE_NAME = "__GT_info.json";
    private static final String POM_FILE_NAME = "pom.xml";

    @Data
    static class Metadata {
        @Alias("jdk_version")
        private String jdkVersion;

        @Alias("change_pom_path")
        private List<String> changePomPathList;

        @Alias("root_path")
        private String rootPath;

        @Alias("old_version")
        private String oldVersion;

        @Alias("both_version")
        private String bothVersion;

        @Alias("new_version")
        private String newVersion;

        @Alias("original_library_list")
        private List<String> originalLibraryList;

        @Alias("target_library_list")
        private List<String> targetLibraryList;
    }

    private List<ChangePOMFileEntity> changePOMList;

    private File projectRootDir;

    private String jdkVersion;

    private List<LibraryEntity> originalLibraryList;

    private List<LibraryEntity> targetLibraryList;


    public InputProjectContext(File projectDir) {
        File metadataFile = FileUtil.file(projectDir, METADATA_FILE_NAME);
        if (metadataFile.isFile()) {
            String content = new FileReader(metadataFile).readString();
            Metadata metadata = JSONUtil.toBean(content, Metadata.class);

            this.projectRootDir = Optional.ofNullable(metadata.getRootPath())
                    .map(path -> {
                                if (path.isEmpty()) {
                                    return projectDir;
                                } else {
                                    return FileUtil.file(projectDir, path);
                                }
                            }
                    )
                    .orElse(projectDir);

            this.jdkVersion = metadata.getJdkVersion();
            this.changePOMList = new ArrayList<>();
            for (String changePomFilePath : metadata.getChangePomPathList()) {
                Path changeDirectoryPath;
                Path base = Paths.get(projectRootDir.getAbsolutePath()).toAbsolutePath().normalize();
                changeDirectoryPath = base.resolve(changePomFilePath).normalize();
                File changeDirectory = changeDirectoryPath.toFile();
                File originalPOMFile = FileUtil.file(changeDirectory, POM_FILE_NAME);
                File oldVersionPOMFile = FileUtil.file(changeDirectory, metadata.getOldVersion());
                File newVersionPOMFile = FileUtil.file(changeDirectory, metadata.getNewVersion());
                File bothVersionPOMFile = FileUtil.file(changeDirectory, metadata.getBothVersion());

                if (FileUtil.exist(originalPOMFile) && FileUtil.exist(oldVersionPOMFile)
                        && FileUtil.exist(newVersionPOMFile) && FileUtil.exist(bothVersionPOMFile)) {
                    ChangePOMFileEntity changePOMFileEntity = new ChangePOMFileEntity();
                    changePOMFileEntity.setChangePOMFileDirectory(changeDirectory);
                    changePOMFileEntity.setOriginalPOMFile(originalPOMFile);
                    changePOMFileEntity.setOldVersionPOMFile(oldVersionPOMFile);
                    changePOMFileEntity.setBothVersionPOMFile(bothVersionPOMFile);
                    changePOMFileEntity.setNewVersionPOMFile(newVersionPOMFile);
                    this.changePOMList.add(changePOMFileEntity);
                } else {
                    throw new RuntimeException(
                            "Required POM files not found in directory '" + changeDirectory.getAbsolutePath() +
                                    "'. Expected: old version='" + metadata.getOldVersion() +
                                    "', new version='" + metadata.getNewVersion() +
                                    "', both version='" + metadata.getBothVersion() + "'."
                    );
                }
            }

            this.originalLibraryList = new ArrayList<>();
            for (String originalLibrary : metadata.getOriginalLibraryList()) {
                List<String> split = StrUtil.split(originalLibrary, ':');
                String groupId = split.get(0);
                String artifactId = split.get(1);
                String version = split.get(2);
                LibraryEntity libraryEntity = new LibraryEntity(groupId, artifactId, version);
                originalLibraryList.add(libraryEntity);
            }

            this.targetLibraryList = new ArrayList<>();
            for (String targetLibrary : metadata.getTargetLibraryList()) {
                List<String> split = StrUtil.split(targetLibrary, ':');
                String groupId = split.get(0);
                String artifactId = split.get(1);
                String version = split.get(2);
                LibraryEntity libraryEntity = new LibraryEntity(groupId, artifactId, version);
                targetLibraryList.add(libraryEntity);
            }
        } else {
            throw new RuntimeException(
                    "Metadata file '" + METADATA_FILE_NAME +
                            "' is missing or not readable in project directory: " +
                            projectDir.getAbsolutePath()
            );
        }
    }

    public void writeOldPOMFile() {
        for (ChangePOMFileEntity changePOMFileEntity : changePOMList) {
            File originalPOMFile = changePOMFileEntity.getOriginalPOMFile();
            File oldVersionPOMFile = changePOMFileEntity.getOldVersionPOMFile();
            String oldContent = new FileReader(oldVersionPOMFile).readString();
            new FileWriter(originalPOMFile).write(oldContent);
        }
    }

    public void writeNewPOMFile() {
        for (ChangePOMFileEntity changePOMFileEntity : changePOMList) {
            File originalPOMFile = changePOMFileEntity.getOriginalPOMFile();
            File newVersionPOMFile = changePOMFileEntity.getNewVersionPOMFile();
            String newContent = new FileReader(newVersionPOMFile).readString();
            new FileWriter(originalPOMFile).write(newContent);
        }
    }
}
