package com.ferryman.api.location.locator.api;

import lombok.Getter;

import java.util.*;

@Getter
public class PerFileApiCallSiteLocateResult {
    public static final Comparator<ApiCallSitePoint> BY_LINE_ASC =
            Comparator.comparing(ApiCallSitePoint::getLineNumber, Comparator.nullsLast(Integer::compareTo));

    private final String filePath;

    // the line number of the import statements that include the library API
    private final Set<Integer> importStatementLineNumberSet;

    // the line number of the other statements (exclude import statements) that include the library API
    private final Set<Integer> callSiteLineNumberSet;

    private final List<ApiCallSitePoint> apiCallSitePointList;

    private Map<Integer, Set<ApiCallSitePoint>> perLineApiCallSitePointMap;

    public PerFileApiCallSiteLocateResult(String filePath, Set<Integer> importStatementLineNumberSet,
                                          Set<Integer> callSiteLineNumberSet, List<ApiCallSitePoint> apiCallSitePointList) {
        if (importStatementLineNumberSet == null) importStatementLineNumberSet = new TreeSet<>();
        if (callSiteLineNumberSet == null) callSiteLineNumberSet = new TreeSet<>();
        if (apiCallSitePointList == null) apiCallSitePointList = new ArrayList<>();

        apiCallSitePointList.sort(BY_LINE_ASC);
        this.filePath = filePath;
        this.importStatementLineNumberSet = importStatementLineNumberSet;
        this.callSiteLineNumberSet = callSiteLineNumberSet;
        this.apiCallSitePointList = apiCallSitePointList;
        processApiCallSitePoint();
    }

    private void processApiCallSitePoint() {
        this.perLineApiCallSitePointMap = new HashMap<>();
        for (ApiCallSitePoint apiCallSitePoint : this.apiCallSitePointList) {
            Integer lineNumber = apiCallSitePoint.getLineNumber();
            Set<ApiCallSitePoint> callSitePointSet = this.perLineApiCallSitePointMap.getOrDefault(lineNumber, new HashSet<>());
            callSitePointSet.add(apiCallSitePoint);
            this.perLineApiCallSitePointMap.put(lineNumber, callSitePointSet);
        }
    }
}
