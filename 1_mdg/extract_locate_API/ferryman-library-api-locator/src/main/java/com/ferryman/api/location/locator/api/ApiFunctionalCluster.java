package com.ferryman.api.location.locator.api;

import lombok.Getter;
import lombok.Setter;

import java.io.File;
import java.util.List;
import java.util.Map;

@Getter
@Setter
public class ApiFunctionalCluster {
    private List<File> involvedFileList;
    private List<Integer> lineNumberList;
    private String slicedClusterCode;
    private List<ApiCallSitePoint> apiCallSitePointList;
    private Map<Integer, List<ApiCallSitePoint>> perLineApiCallSitePointMap;

    public ApiFunctionalCluster() {
        
    }
}
