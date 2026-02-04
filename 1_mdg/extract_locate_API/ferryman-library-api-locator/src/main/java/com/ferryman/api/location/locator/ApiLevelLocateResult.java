package com.ferryman.api.location.locator;

import com.ferryman.api.location.locator.api.ApiCallSitePoint;
import com.ferryman.api.location.locator.api.PerFileApiCallSiteLocateResult;
import lombok.Getter;

import java.util.*;

@Getter
public class ApiLevelLocateResult {
    private final Map<String, PerFileApiCallSiteLocateResult> perFileApiCallSiteLocateResultMap;

    public ApiLevelLocateResult() {
        this.perFileApiCallSiteLocateResultMap = new HashMap<>();
    }

    public void addPerFileApiCallSiteLocateResult(String filePath, PerFileApiCallSiteLocateResult perFileApiCallSiteLocateResult) {
        perFileApiCallSiteLocateResultMap.put(filePath, perFileApiCallSiteLocateResult);
    }

    public List<ApiCallSitePoint> getApiCallSitePointInFile(String filePath) {
        PerFileApiCallSiteLocateResult fileApiCallSiteLocateResult = perFileApiCallSiteLocateResultMap.get(filePath);
        if (fileApiCallSiteLocateResult == null) return new ArrayList<>();

        return fileApiCallSiteLocateResult.getApiCallSitePointList();
    }

    public Map<Integer, Set<ApiCallSitePoint>> getApiCallSitePointPerLineInFile(String filePath) {
        PerFileApiCallSiteLocateResult fileApiCallSiteLocateResult = perFileApiCallSiteLocateResultMap.get(filePath);
        if (fileApiCallSiteLocateResult == null) return new HashMap<>();

        return fileApiCallSiteLocateResult.getPerLineApiCallSitePointMap();
    }
}
