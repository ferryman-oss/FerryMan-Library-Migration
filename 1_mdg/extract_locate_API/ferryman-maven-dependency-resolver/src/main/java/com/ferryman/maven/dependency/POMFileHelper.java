package com.ferryman.maven.dependency;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.ReUtil;
import org.apache.maven.model.Build;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Model;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;

import java.io.File;
import java.io.FileReader;
import java.util.*;


public class POMFileHelper {

    private static final String REGEX = "\\$\\{(.+?)\\}";
    private static final String SOURCE_DIRECTORY_KEY = "sourceDirectory";
    private static final String SOURCE_OUTPUT_DIRECTORY_KEY = "sourceOutputDirectory";
    private static final String TEST_DIRECTORY_KEY = "testDirectory";
    private static final String TEST_OUTPUT_DIRECTORY_KEY = "testOutputDirectory";

    public static Map<String, String> getProperty(File pomFile) {
        Model model = getModel(pomFile);
        Map<String, String> propertyMap = new HashMap<>();
        propertyMap.put("project.basedir", pomFile.getParentFile().getAbsolutePath());
        propertyMap.put("basedir", pomFile.getParentFile().getAbsolutePath());
        if (model != null) {
            Build build = model.getBuild();
            if (build != null) {
                String sourceDirectory = build.getSourceDirectory();
                String sourceOutputDirectory = build.getOutputDirectory();
                String testSourceDirectory = build.getTestSourceDirectory();
                String testOutputDirectory = build.getTestOutputDirectory();
                if (sourceDirectory != null) {
                    propertyMap.put(SOURCE_DIRECTORY_KEY, sourceDirectory);
                }
                if (sourceOutputDirectory != null) {
                    propertyMap.put(SOURCE_OUTPUT_DIRECTORY_KEY, sourceOutputDirectory);
                }
                if (testSourceDirectory != null) {
                    propertyMap.put(TEST_DIRECTORY_KEY, testSourceDirectory);
                }
                if (testOutputDirectory != null) {
                    propertyMap.put(TEST_OUTPUT_DIRECTORY_KEY, testOutputDirectory);
                }
            }
            Properties properties = model.getProperties();
            if (properties != null) {
                Set<Map.Entry<Object, Object>> entrySet = properties.entrySet();
                for (Map.Entry<Object, Object> entry : entrySet) {
                    String key = entry.getKey().toString();
                    Object value = entry.getValue();
                    if (value != null) {
                        propertyMap.put(key, value.toString());
                    }
                }
            }
        }
        return propertyMap;
    }

    public static Map<String, String> mergeProperty(Map<String, String> parentProperty, Map<String, String> currentProperty) {
        Map<String, String> mergedProperty = new HashMap<>(parentProperty);
        mergedProperty.putAll(currentProperty);
        return mergedProperty;
    }

    public static String normalize(File pomFile, String string) {
        Model model = getModel(pomFile);
        if (model == null) return string;
        Properties properties = model.getProperties();
        properties.put("project.basedir", pomFile.getParentFile().getAbsolutePath());
        properties.put("basedir", pomFile.getParentFile().getAbsolutePath());
        String normalizedString = string;
        try {
            normalizedString = ReUtil.replaceAll(string, REGEX, matchResult -> {
                String key = matchResult.group(1);
                return properties.getOrDefault(key, key).toString();
            });
        } catch (Exception ignored) {
        }
        return normalizedString;
    }

    public static String normalize(String string, Map<String, String> propertyMap) {
        String normalizedString = string;
        try {
            normalizedString = ReUtil.replaceAll(string, REGEX, matchResult -> {
                String key = matchResult.group(1);
                return propertyMap.getOrDefault(key, key);
            });
        } catch (Exception ignored) {
        }
        return normalizedString;
    }

    public static Dependency getDependency(File pomFile, String groupId, String artifactId) {
        Model model = getModel(pomFile);
        if (model == null) return null;
        List<Dependency> dependencies = model.getDependencies();
        if (dependencies != null && !dependencies.isEmpty()) {
            for (Dependency dependency : dependencies) {
                if (dependency.getGroupId().equals(groupId) && dependency.getArtifactId().equals(artifactId)) {
                    return dependency;
                }
            }
        }
        return null;
    }

    public static File getSourceDirectory(File pomFile, Map<String, String> parentProperties) {
        Model model = getModel(pomFile);
        File parentFile = pomFile.getParentFile();
        String sourceDirectory = null;
        if (model != null) {
            Build build = model.getBuild();
            if (build != null) {
                sourceDirectory = build.getSourceDirectory();
            }
        }

        if (sourceDirectory == null) {
            sourceDirectory = parentProperties.getOrDefault(SOURCE_DIRECTORY_KEY, null);
        }
        if (sourceDirectory != null) {
            sourceDirectory = normalize(sourceDirectory, parentProperties);
            if (FileUtil.isAbsolutePath(sourceDirectory)) {
                return FileUtil.file(sourceDirectory);
            } else {
                return FileUtil.file(parentFile, sourceDirectory);
            }
        } else {
            return FileUtil.file(parentFile, "src", "main", "java");
        }
    }

    public static File getTestcaseDirectory(File pomFile, Map<String, String> parentProperties) {
        Model model = getModel(pomFile);
        File parentFile = pomFile.getParentFile();
        String testSourceDirectory = null;
        if (model != null) {
            Build build = model.getBuild();
            if (build != null) {
                testSourceDirectory = build.getTestSourceDirectory();
            }
        }
        if (testSourceDirectory == null) {
            testSourceDirectory = parentProperties.getOrDefault(TEST_DIRECTORY_KEY, null);
        }
        if (testSourceDirectory != null) {
            testSourceDirectory = normalize(testSourceDirectory, parentProperties);
            if (FileUtil.isAbsolutePath(testSourceDirectory)) {
                return FileUtil.file(testSourceDirectory);
            } else {
                return FileUtil.file(parentFile, testSourceDirectory);
            }
        } else {
            return FileUtil.file(parentFile, "src", "test", "java");
        }
    }

    public static File getSourceOutputDirectory(File pomFile, Map<String, String> parentProperties) {
        Model model = getModel(pomFile);
        File parentFile = pomFile.getParentFile();
        String outputDirectory = null;
        if (model != null) {
            Build build = model.getBuild();
            if (build != null) {
                outputDirectory = build.getOutputDirectory();
            }
        }

        if (outputDirectory == null) {
            outputDirectory = parentProperties.getOrDefault(SOURCE_OUTPUT_DIRECTORY_KEY, null);
        }
        if (outputDirectory != null) {
            outputDirectory = normalize(outputDirectory, parentProperties);
            if (FileUtil.isAbsolutePath(outputDirectory)) {
                return FileUtil.file(outputDirectory);
            } else {
                return FileUtil.file(parentFile, outputDirectory);
            }
        } else {
            return FileUtil.file(parentFile, "target", "classes");
        }
    }

    public static File getTestcaseOutputDirectory(File pomFile, Map<String, String> parentProperties) {
        Model model = getModel(pomFile);
        File parentFile = pomFile.getParentFile();
        String testOutputDirectory = null;
        if (model != null) {
            Build build = model.getBuild();
            if (build != null) {
                testOutputDirectory = build.getTestOutputDirectory();
            }
        }
        if (testOutputDirectory == null) {
            testOutputDirectory = parentProperties.getOrDefault(TEST_OUTPUT_DIRECTORY_KEY, null);
        }
        if (testOutputDirectory != null) {
            testOutputDirectory = normalize(testOutputDirectory, parentProperties);
            if (FileUtil.isAbsolutePath(testOutputDirectory)) {
                return FileUtil.file(testOutputDirectory);
            } else {
                return FileUtil.file(parentFile, testOutputDirectory);
            }
        } else {
            return FileUtil.file(parentFile, "target", "test-classes");
        }
    }

    private static Model getModel(File pomFile) {
        try {
            FileReader fileReader = new FileReader(pomFile.getAbsolutePath());
            MavenXpp3Reader reader = new MavenXpp3Reader();
            return reader.read(fileReader);
        } catch (Exception e) {
            return null;
        }
    }
}
