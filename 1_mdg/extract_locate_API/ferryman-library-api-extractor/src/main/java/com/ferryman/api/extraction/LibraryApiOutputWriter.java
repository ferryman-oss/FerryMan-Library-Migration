package com.ferryman.api.extraction;

import cn.hutool.core.annotation.Alias;
import cn.hutool.core.io.file.FileWriter;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ferryman.api.extraction.entity.ExtractLibraryApiTask;
import com.ferryman.api.extraction.entity.LibraryApiResult;
import com.ferryman.common.entity.ApiSignature;
import lombok.Getter;
import lombok.Setter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * java -jar ferryman-library-api-extractor/target/ferryman-library-api-extractor-1.0-SNAPSHOT.jar -g commons-collection4 -a commons-collection4 -v 4.5.0 -s /Users/UserName/Downloads/commons-collections4-4.5.0-sources -o ./test.json
 */
public class LibraryApiOutputWriter {

    private final ExtractLibraryApiTask extractLibraryApiTask;

    private final LibraryApiResult libraryApiResult;

    public LibraryApiOutputWriter(ExtractLibraryApiTask extractLibraryApiTask, LibraryApiResult libraryApiResult) {
        this.extractLibraryApiTask = extractLibraryApiTask;
        this.libraryApiResult = libraryApiResult;
    }

    public File writeAllApi() {
        AllApiOutputResult allApiOutputResult = new AllApiOutputResult();

        // class api
        List<OutputEntity> classApiEntityList = new ArrayList<>();
        for (ApiSignature apiSignature : libraryApiResult.getClassApiList()) {
            OutputEntity outputEntity = transformToOutputEntity(this.extractLibraryApiTask, apiSignature);
            classApiEntityList.add(outputEntity);
        }
        allApiOutputResult.setClassApiOutptList(classApiEntityList);


        // method api
        List<OutputEntity> methodApiEntityList = new ArrayList<>();
        for (ApiSignature apiSignature : libraryApiResult.getMethodApiList()) {
            OutputEntity outputEntity = transformToOutputEntity(this.extractLibraryApiTask, apiSignature);
            methodApiEntityList.add(outputEntity);
        }
        allApiOutputResult.setMethodApiOutputList(methodApiEntityList);

        // field api
        List<OutputEntity> fieldApiEntityList = new ArrayList<>();
        for (ApiSignature apiSignature : libraryApiResult.getFieldApiList()) {
            OutputEntity outputEntity = transformToOutputEntity(this.extractLibraryApiTask, apiSignature);
            fieldApiEntityList.add(outputEntity);
        }
        allApiOutputResult.setFieldApiOutputList(fieldApiEntityList);

        File outputFile = extractLibraryApiTask.getOutputFile();
        return new FileWriter(outputFile).write(JSONUtil.toJsonPrettyStr(allApiOutputResult));
    }

    public File writeClassApi() {
        List<OutputEntity> outputEntityList = new ArrayList<>();
        List<ApiSignature> classApiList = libraryApiResult.getClassApiList();
        for (ApiSignature apiSignature : classApiList) {
            OutputEntity outputEntity = transformToOutputEntity(this.extractLibraryApiTask, apiSignature);
            outputEntityList.add(outputEntity);
        }
        File outputFile = extractLibraryApiTask.getOutputFile();
        return new FileWriter(outputFile).write(JSONUtil.toJsonPrettyStr(outputEntityList));
    }

    public File writeMethodApi() {
        List<OutputEntity> outputEntityList = new ArrayList<>();
        List<ApiSignature> methodApiList = libraryApiResult.getMethodApiList();
        for (ApiSignature apiSignature : methodApiList) {
            OutputEntity outputEntity = transformToOutputEntity(this.extractLibraryApiTask, apiSignature);
            outputEntityList.add(outputEntity);
        }
        File outputFile = extractLibraryApiTask.getOutputFile();
        return new FileWriter(outputFile).write(JSONUtil.toJsonPrettyStr(outputEntityList));
    }

    public File writeFieldApi() {
        List<OutputEntity> outputEntityList = new ArrayList<>();
        List<ApiSignature> fieldApiList = libraryApiResult.getFieldApiList();
        for (ApiSignature apiSignature : fieldApiList) {
            OutputEntity outputEntity = transformToOutputEntity(this.extractLibraryApiTask, apiSignature);
            outputEntityList.add(outputEntity);
        }
        File outputFile = extractLibraryApiTask.getOutputFile();
        return new FileWriter(outputFile).write(JSONUtil.toJsonPrettyStr(outputEntityList));
    }

    private static OutputEntity transformToOutputEntity(ExtractLibraryApiTask extractLibraryApiTask, ApiSignature apiSignature) {
        String groupId = extractLibraryApiTask.getGroupId();
        String artifactId = extractLibraryApiTask.getArtifactId();
        String version = extractLibraryApiTask.getVersion();

        OutputEntity outputEntity = new OutputEntity();
        outputEntity.setGroupId(groupId);
        outputEntity.setArtifactId(artifactId);
        outputEntity.setVersion(version);

        outputEntity.setJavaDoc(apiSignature.getJavaDoc());
        outputEntity.setApiType(apiSignature.getApiType().getTypeName());
        outputEntity.setMethodReturnType(apiSignature.getMethodReturnType());

        // generate the api signature
        String apiSign = getSignature(apiSignature);
        outputEntity.setApiSignature(apiSign);

        // generate the full api signature
        String librarySignature = extractLibraryApiTask.getLibrarySignature();
        String fullApiSign = librarySignature + "<L>" + apiSign;
        outputEntity.setFullApiSignature(fullApiSign);

        return outputEntity;
    }

    private static String getSignature(ApiSignature apiSignature) {
        String className;
        switch (apiSignature.getApiType()) {
            case CLASS, CONSTRUCTOR:
                return apiSignature.getTypeName();
            case METHOD:
                className = apiSignature.getDeclaringClassName().replace('$', '.');
                String methodName = apiSignature.getMethodName();
                String paramList = StrUtil.join(", ", apiSignature.getMethodParamList());
                return className + "." + methodName + "(" + paramList + ")";
            case FIELD:
                className = apiSignature.getDeclaringClassName().replace('$', '.');
                return className + "." + apiSignature.getFieldName();
            default:
                return null;
        }
    }


    @Getter
    @Setter
    static class OutputEntity {
        @Alias("GroupID")
        private String groupId;

        @Alias("ArtifactID")
        private String artifactId;

        @Alias("Version")
        private String version;

        @Alias("ApiType")
        private String apiType;

        @Alias("MethodReturnType")
        private String methodReturnType;

        @Alias("ApiSign")
        private String apiSignature;

        @Alias("FullApiSign")
        private String fullApiSignature;

        @Alias("JavaDoc")
        private String javaDoc;
    }

    @Getter
    @Setter
    static class AllApiOutputResult {
        @Alias("MethodApiList")
        private List<OutputEntity> methodApiOutputList;

        @Alias("ClassApiList")
        private List<OutputEntity> classApiOutptList;

        @Alias("FieldApiList")
        private List<OutputEntity> fieldApiOutputList;
    }
}
