package com.ferryman.api.extraction.entity;

import cn.hutool.core.annotation.Alias;
import com.ferryman.common.entity.ApiSignature;

import java.util.ArrayList;
import java.util.List;

public class LibraryApiResult {
    @Alias("class_api_list")
    private final List<ApiSignature> classApiList = new ArrayList<>();

    @Alias("method_api_list")
    private final List<ApiSignature> methodApiList = new ArrayList<>();

    @Alias("field_api_list")
    private final List<ApiSignature> fieldApiList = new ArrayList<>();

    public LibraryApiResult() {

    }

    public void addClassApi(ApiSignature apiSignature) {
        this.classApiList.add(apiSignature);
    }

    public void addMethodApi(ApiSignature apiSignature) {
        this.methodApiList.add(apiSignature);
    }

    public void addFieldApi(ApiSignature apiSignature) {
        this.fieldApiList.add(apiSignature);
    }

    public void mergeApiResult(LibraryApiResult apiResult) {
        this.classApiList.addAll(apiResult.getClassApiList());
        this.methodApiList.addAll(apiResult.getMethodApiList());
        this.fieldApiList.addAll(apiResult.getFieldApiList());
    }

    public List<ApiSignature> getClassApiList() {
        return classApiList;
    }

    public List<ApiSignature> getFieldApiList() {
        return fieldApiList;
    }

    public List<ApiSignature> getMethodApiList() {
        return methodApiList;
    }

    public List<ApiSignature> getAllApiList() {
        List<ApiSignature> allApiSignatureList = new ArrayList<>();
        allApiSignatureList.addAll(classApiList);
        allApiSignatureList.addAll(methodApiList);
        allApiSignatureList.addAll(fieldApiList);
        return allApiSignatureList;
    }
}
