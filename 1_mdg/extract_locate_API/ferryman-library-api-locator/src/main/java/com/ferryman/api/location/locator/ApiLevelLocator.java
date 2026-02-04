package com.ferryman.api.location.locator;

import cn.hutool.core.io.FileUtil;
import com.ferryman.api.location.locator.api.ApiFunctionalCluster;
import com.ferryman.api.location.slicing.ForwardAndBackwardSlicer;
import com.ferryman.api.location.locator.api.ApiCallSiteLocator;
import com.ferryman.api.location.locator.api.PerFileApiCallSiteLocateResult;
import com.ferryman.common.util.CodeUtil;
import com.ferryman.maven.dependency.module.MavenProjectModel;

import java.io.File;
import java.util.*;

public final class ApiLevelLocator {

    public static ApiLevelLocateResult locate(MavenProjectModel oldProjectModel, List<File> sourceFileList,
                                              String jdkVersion, Map<String, List<String>> libraryClassNameMap) {
        ApiCallSiteLocator apiLocator = new ApiCallSiteLocator(oldProjectModel, jdkVersion,
                sourceFileList, libraryClassNameMap);
        List<PerFileApiCallSiteLocateResult> fileApiCallSiteLocateResultList = apiLocator.locate();

        // retrieve jar file list
        List<String> classpathList = oldProjectModel.getClasspathList();
        List<File> jarFileList = classpathList.stream().map(FileUtil::file).toList();

        // start clustering the api invocation
        ApiLevelLocateResult locateResult = new ApiLevelLocateResult();
        for (PerFileApiCallSiteLocateResult fileApiCallSiteLocateResult : fileApiCallSiteLocateResultList) {
            String filePath = fileApiCallSiteLocateResult.getFilePath();
            locateResult.addPerFileApiCallSiteLocateResult(filePath, fileApiCallSiteLocateResult);
        }

        return locateResult;
    }

    private static List<ApiFunctionalCluster> locateInPerFile(List<File> jarFileList,
                                                              PerFileApiCallSiteLocateResult perFileApiCallSiteLocateResult) {
        List<ApiFunctionalCluster> functionalClusterList = new ArrayList<>();

        String filePath = perFileApiCallSiteLocateResult.getFilePath();
        File codeFile = FileUtil.file(filePath);
        Set<Integer> callSiteLineNumberSet = perFileApiCallSiteLocateResult.getCallSiteLineNumberSet();
        Set<Integer> visitedLineNumberSet = new HashSet<>();

        DisjointSetUnion disjointSet = new DisjointSetUnion(CodeUtil.countLOC(codeFile) + 10);

        for (Integer lineNumber : callSiteLineNumberSet) {
            if (visitedLineNumberSet.contains(lineNumber)) continue;
            Set<Integer> slicedLineNumberSet = ForwardAndBackwardSlicer.slicing(codeFile, jarFileList, List.of(lineNumber));
            visitedLineNumberSet.addAll(slicedLineNumberSet);

            // union the API functional cluster
            for (Integer slicedLineNumber : slicedLineNumberSet) {
                disjointSet.union(lineNumber, slicedLineNumber);
            }
        }

        return functionalClusterList;
    }

    /**
     * Disjoint Set Union (Union-Find)
     * - Path compression (path halving)
     * - Union by size
     * Useful for: connectivity queries, dynamic merging, Kruskal's MST, etc.
     */
    static class DisjointSetUnion {
        private final int[] parent; // parent[i] is the parent of i; if parent[i] == i, then i is a root
        private final int[] size;   // size[root] stores the size of the set represented by 'root'
        private int components;     // current number of disjoint sets

        public DisjointSetUnion(int n) {
            if (n <= 0) {
                throw new IllegalArgumentException("n must be positive");
            }
            this.parent = new int[n];
            this.size = new int[n];
            this.components = n;
            for (int i = 0; i < n; i++) {
                parent[i] = i;
                size[i] = 1;
            }
        }

        /**
         * Find the representative (root) of element x with path compression (halving).
         */
        public int find(int x) {
            checkIndex(x);
            while (x != parent[x]) {
                // Path halving: make x point to its grandparent to shorten the path
                parent[x] = parent[parent[x]];
                x = parent[x];
            }
            return x;
        }

        /**
         * Union the sets containing a and b.
         * Returns false if they are already in the same set; otherwise unions and returns true.
         */
        public boolean union(int a, int b) {
            int ra = find(a);
            int rb = find(b);
            if (ra == rb) return false;

            // Union by size: attach smaller tree under the larger one
            if (size[ra] < size[rb]) {
                int tmp = ra;
                ra = rb;
                rb = tmp;
            }
            parent[rb] = ra;
            size[ra] += size[rb];
            components--;
            return true;
        }

        /**
         * Check whether a and b are in the same set.
         */
        public boolean connected(int a, int b) {
            return find(a) == find(b);
        }

        /**
         * Get the size of the set that contains x.
         */
        public int sizeOf(int x) {
            int rx = find(x);
            return size[rx];
        }

        /**
         * Get the current number of disjoint sets.
         */
        public int count() {
            return components;
        }

        /**
         * Get total number of elements.
         */
        public int n() {
            return parent.length;
        }

        private void checkIndex(int x) {
            if (x < 0 || x >= parent.length) {
                throw new IndexOutOfBoundsException("Index out of bounds: " + x +
                        " (valid range 0.." + (parent.length - 1) + ")");
            }
        }
    }
}
