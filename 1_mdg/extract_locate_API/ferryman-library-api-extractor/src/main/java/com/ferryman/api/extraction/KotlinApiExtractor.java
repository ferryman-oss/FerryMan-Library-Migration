package com.ferryman.api.extraction;

import com.ferryman.api.extraction.entity.LibraryApiResult;
import com.ferryman.common.entity.ApiSignature;
import com.ferryman.common.enums.ApiTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys;
import org.jetbrains.kotlin.cli.common.messages.MessageCollector;
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles;
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment;
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer;
import org.jetbrains.kotlin.com.intellij.psi.PsiElement;
import org.jetbrains.kotlin.com.intellij.psi.PsiManager;
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.kotlin.com.intellij.testFramework.LightVirtualFile;
import org.jetbrains.kotlin.config.CompilerConfiguration;
import org.jetbrains.kotlin.idea.KotlinFileType;
import org.jetbrains.kotlin.kdoc.psi.api.KDoc;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.psi.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
public class KotlinApiExtractor {

    private static final Map<String, String> KOTLIN_TO_JAVA_TYPE_MAP = new HashMap<>();

    static {
        // Kotlin primitive types to Java types
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Int", "int");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Long", "long");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Short", "short");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Byte", "byte");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Float", "float");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Double", "double");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Boolean", "boolean");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Char", "char");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.Unit", "void");

        // Kotlin standard library to Java
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.String", "java.lang.String");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.List", "java.util.List");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.Set", "java.util.Set");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.Map", "java.util.Map");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.Collection", "java.util.Collection");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.Iterable", "java.lang.Iterable");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.MutableList", "java.util.List");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.MutableSet", "java.util.Set");
        KOTLIN_TO_JAVA_TYPE_MAP.put("kotlin.collections.MutableMap", "java.util.Map");
    }

    public LibraryApiResult extractFromKotlinFiles(List<File> kotlinFiles, String librarySignature) {
        LibraryApiResult result = new LibraryApiResult();

        if (kotlinFiles == null || kotlinFiles.isEmpty()) {
            return result;
        }

        var disposable = Disposer.newDisposable();
        try {
            CompilerConfiguration configuration = new CompilerConfiguration();
            configuration.put(CLIConfigurationKeys.MESSAGE_COLLECTOR_KEY,
                    new MessageCollector() {
                        @Override
                        public void clear() {
                        }

                        @Override
                        public boolean hasErrors() {
                            return false;
                        }

                        @Override
                        public void report(org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity severity,
                                           String message,
                                           org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation location) {
                        }
                    });

            KotlinCoreEnvironment environment = KotlinCoreEnvironment.createForProduction(
                    disposable,
                    configuration,
                    EnvironmentConfigFiles.JVM_CONFIG_FILES
            );

            PsiManager psiManager = PsiManager.getInstance(environment.getProject());

            for (File kotlinFile : kotlinFiles) {
                try {
                    extractApiFromFile(kotlinFile, psiManager, result, librarySignature);
                } catch (Exception e) {
                    log.error("Failed to extract API from Kotlin file: {}", kotlinFile.getAbsolutePath(), e);
                }
            }
        } finally {
            Disposer.dispose(disposable);
        }

        return result;
    }

    private void extractApiFromFile(File kotlinFile, PsiManager psiManager,
                                    LibraryApiResult result, String librarySignature) throws IOException {
        String content = Files.readString(kotlinFile.toPath());
        LightVirtualFile virtualFile = new LightVirtualFile(kotlinFile.getName(), KotlinFileType.INSTANCE, content);

        KtFile ktFile = (KtFile) psiManager.findFile(virtualFile);
        if (ktFile == null) {
            log.warn("Failed to parse Kotlin file: {}", kotlinFile.getAbsolutePath());
            return;
        }

        String packageName = ktFile.getPackageFqName().asString();

        // Extract classes
        for (KtClass ktClass : PsiTreeUtil.findChildrenOfType(ktFile, KtClass.class)) {
            if (isPublic(ktClass)) {
                extractClassApi(ktClass, packageName, result, librarySignature);
            }
        }

        // Extract objects
        for (KtObjectDeclaration ktObject : PsiTreeUtil.findChildrenOfType(ktFile, KtObjectDeclaration.class)) {
            if (isPublic(ktObject) && !ktObject.isCompanion()) {
                extractObjectApi(ktObject, packageName, result, librarySignature);
            }
        }
    }

    private void extractClassApi(KtClass ktClass, String packageName,
                                 LibraryApiResult result, String librarySignature) {
        String className = ktClass.getName();
        if (className == null) {
            return;
        }

        String qualifiedName = getQualifiedName(ktClass, packageName, className);

        // Add class API
        ApiSignature classApi = new ApiSignature();
        classApi.setApiType(ApiTypeEnum.CLASS);
        classApi.setTypeName(qualifiedName);
        classApi.setJavaDoc(extractKDoc(ktClass));
        classApi.setBelongedLibrary(librarySignature);
        result.addClassApi(classApi);

        // Extract primary constructor
        KtPrimaryConstructor primaryConstructor = ktClass.getPrimaryConstructor();
        if (primaryConstructor != null && isPublic(primaryConstructor)) {
            extractConstructor(primaryConstructor, qualifiedName, className, result, librarySignature);
        }

        // Extract secondary constructors
        for (KtSecondaryConstructor constructor : ktClass.getSecondaryConstructors()) {
            if (isPublic(constructor)) {
                extractConstructor(constructor, qualifiedName, className, result, librarySignature);
            }
        }

        // Extract methods
        for (KtNamedFunction function : ktClass.getDeclarations().stream()
                .filter(d -> d instanceof KtNamedFunction)
                .map(d -> (KtNamedFunction) d)
                .toList()) {
            if (isPublic(function) && !function.hasModifier(KtTokens.OVERRIDE_KEYWORD)) {
                extractMethod(function, qualifiedName, result, librarySignature);
            }
        }

        // Extract properties (as fields)
        for (KtProperty property : ktClass.getDeclarations().stream()
                .filter(d -> d instanceof KtProperty)
                .map(d -> (KtProperty) d)
                .toList()) {
            if (isPublic(property)) {
                extractProperty(property, qualifiedName, result, librarySignature);
            }
        }

        // Extract companion object members
        KtObjectDeclaration companionObject = ktClass.getCompanionObjects().stream().findFirst().orElse(null);
        if (companionObject != null && isPublic(companionObject)) {
            extractCompanionObjectMembers(companionObject, qualifiedName, result, librarySignature);
        }

        // Process data class generated methods
        if (ktClass.isData()) {
            List<ApiSignature> dataClassMethods = generateDataClassMethods(ktClass, qualifiedName, librarySignature);
            for (ApiSignature method : dataClassMethods) {
                result.addMethodApi(method);
            }
        }
    }

    private void extractObjectApi(KtObjectDeclaration ktObject, String packageName,
                                  LibraryApiResult result, String librarySignature) {
        String objectName = ktObject.getName();
        if (objectName == null) {
            return;
        }

        String qualifiedName = getQualifiedName(ktObject, packageName, objectName);

        // Add class API for object
        ApiSignature classApi = new ApiSignature();
        classApi.setApiType(ApiTypeEnum.CLASS);
        classApi.setTypeName(qualifiedName);
        classApi.setJavaDoc(extractKDoc(ktObject));
        classApi.setBelongedLibrary(librarySignature);
        result.addClassApi(classApi);

        // Extract methods
        for (KtNamedFunction function : ktObject.getDeclarations().stream()
                .filter(d -> d instanceof KtNamedFunction)
                .map(d -> (KtNamedFunction) d)
                .toList()) {
            if (isPublic(function)) {
                extractMethod(function, qualifiedName, result, librarySignature);
            }
        }

        // Extract properties
        for (KtProperty property : ktObject.getDeclarations().stream()
                .filter(d -> d instanceof KtProperty)
                .map(d -> (KtProperty) d)
                .toList()) {
            if (isPublic(property)) {
                extractProperty(property, qualifiedName, result, librarySignature);
            }
        }
    }

    private void extractConstructor(KtDeclaration constructor, String qualifiedClassName,
                                    String simpleClassName, LibraryApiResult result, String librarySignature) {
        ApiSignature methodApi = new ApiSignature();
        methodApi.setApiType(ApiTypeEnum.METHOD);
        methodApi.setDeclaringClassName(qualifiedClassName);
        methodApi.setMethodName(simpleClassName);
        methodApi.setMethodReturnType("void");

        List<String> params = new ArrayList<>();
        List<KtParameter> parameters = null;

        if (constructor instanceof KtPrimaryConstructor) {
            parameters = ((KtPrimaryConstructor) constructor).getValueParameters();
        } else if (constructor instanceof KtSecondaryConstructor) {
            parameters = ((KtSecondaryConstructor) constructor).getValueParameters();
        }

        if (parameters != null) {
            for (KtParameter param : parameters) {
                String paramType = extractType(param.getTypeReference());
                params.add(paramType);
            }
        }

        methodApi.setMethodParamList(params);
        methodApi.setJavaDoc(extractKDoc(constructor));
        methodApi.setBelongedLibrary(librarySignature);
        result.addMethodApi(methodApi);
    }

    private void extractMethod(KtNamedFunction function, String declaringClassName,
                               LibraryApiResult result, String librarySignature) {
        String methodName = function.getName();
        if (methodName == null) {
            return;
        }

        ApiSignature methodApi = new ApiSignature();
        methodApi.setApiType(ApiTypeEnum.METHOD);
        methodApi.setDeclaringClassName(declaringClassName);
        methodApi.setMethodName(methodName);

        String returnType = extractType(function.getTypeReference());
        if (returnType == null || returnType.isEmpty()) {
            returnType = "void";
        }
        methodApi.setMethodReturnType(returnType);

        List<String> params = new ArrayList<>();
        for (KtParameter param : function.getValueParameters()) {
            String paramType = extractType(param.getTypeReference());
            params.add(paramType);
        }
        methodApi.setMethodParamList(params);

        methodApi.setJavaDoc(extractKDoc(function));
        methodApi.setBelongedLibrary(librarySignature);
        result.addMethodApi(methodApi);
    }

    private void extractProperty(KtProperty property, String declaringClassName,
                                 LibraryApiResult result, String librarySignature) {
        String propertyName = property.getName();
        if (propertyName == null) {
            return;
        }

        ApiSignature fieldApi = new ApiSignature();
        fieldApi.setApiType(ApiTypeEnum.FIELD);
        fieldApi.setFieldName(propertyName);
        fieldApi.setDeclaringClassName(declaringClassName);

        String fieldType = extractType(property.getTypeReference());
        fieldApi.setTypeName(fieldType);

        fieldApi.setJavaDoc(extractKDoc(property));
        fieldApi.setBelongedLibrary(librarySignature);
        result.addFieldApi(fieldApi);
    }

    private void extractCompanionObjectMembers(KtObjectDeclaration companionObject, String declaringClassName,
                                               LibraryApiResult result, String librarySignature) {
        // Extract companion object methods
        for (KtNamedFunction function : companionObject.getDeclarations().stream()
                .filter(d -> d instanceof KtNamedFunction)
                .map(d -> (KtNamedFunction) d)
                .toList()) {
            if (isPublic(function)) {
                extractMethod(function, declaringClassName, result, librarySignature);
            }
        }

        // Extract companion object properties
        for (KtProperty property : companionObject.getDeclarations().stream()
                .filter(d -> d instanceof KtProperty)
                .map(d -> (KtProperty) d)
                .toList()) {
            if (isPublic(property)) {
                extractProperty(property, declaringClassName, result, librarySignature);
            }
        }
    }

    private String getQualifiedName(KtDeclaration declaration, String packageName, String simpleName) {
        // Check if it's a nested class
        PsiElement parent = declaration.getParent();
        if (parent instanceof KtClassBody) {
            PsiElement grandParent = parent.getParent();
            if (grandParent instanceof KtClass) {
                KtClass parentClass = (KtClass) grandParent;
                String parentQualifiedName = getQualifiedName(parentClass, packageName, parentClass.getName());
                return parentQualifiedName + "$" + simpleName;
            }
        }

        if (packageName.isEmpty()) {
            return simpleName;
        }
        return packageName + "." + simpleName;
    }

    private boolean isPublic(KtDeclaration declaration) {
        // In Kotlin, declarations are public by default
        return !declaration.hasModifier(KtTokens.PRIVATE_KEYWORD) &&
                !declaration.hasModifier(KtTokens.PROTECTED_KEYWORD) &&
                !declaration.hasModifier(KtTokens.INTERNAL_KEYWORD);
    }

    private String extractType(KtTypeReference typeReference) {
        if (typeReference == null) {
            return "void";
        }

        String typeText = typeReference.getText();

        // Remove nullable marker
        typeText = typeText.replace("?", "");

        // Handle generic types - extract base type
        int genericStart = typeText.indexOf('<');
        if (genericStart > 0) {
            String baseType = typeText.substring(0, genericStart).trim();
            return mapKotlinTypeToJava(baseType);
        }

        return mapKotlinTypeToJava(typeText.trim());
    }

    private String mapKotlinTypeToJava(String kotlinType) {
        // Direct mapping
        if (KOTLIN_TO_JAVA_TYPE_MAP.containsKey(kotlinType)) {
            return KOTLIN_TO_JAVA_TYPE_MAP.get(kotlinType);
        }

        // Handle simple type names (without package)
        switch (kotlinType) {
            case "Int":
                return "int";
            case "Long":
                return "long";
            case "Short":
                return "short";
            case "Byte":
                return "byte";
            case "Float":
                return "float";
            case "Double":
                return "double";
            case "Boolean":
                return "boolean";
            case "Char":
                return "char";
            case "Unit":
                return "void";
            case "String":
                return "java.lang.String";
            case "List":
                return "java.util.List";
            case "Set":
                return "java.util.Set";
            case "Map":
                return "java.util.Map";
            case "Collection":
                return "java.util.Collection";
            case "MutableList":
                return "java.util.List";
            case "MutableSet":
                return "java.util.Set";
            case "MutableMap":
                return "java.util.Map";
            default:
                // For custom types, return as-is
                // If it doesn't contain a dot, it might be a class in the same package
                return kotlinType;
        }
    }

    private String extractKDoc(KtDeclaration declaration) {
        KDoc docComment = declaration.getDocComment();
        if (docComment != null) {
            return docComment.getText();
        }
        return "";
    }

    /**
     * Generate methods automatically created for Kotlin data classes
     * Data classes automatically generate:
     * - copy() method with parameters for each primary constructor property
     * - componentN() methods for destructuring
     * - equals(), hashCode(), toString() methods
     */
    private List<ApiSignature> generateDataClassMethods(KtClass dataClass, String qualifiedName, String librarySignature) {
        List<ApiSignature> methods = new ArrayList<>();

        // Get primary constructor parameters (data class properties)
        KtPrimaryConstructor primaryConstructor = dataClass.getPrimaryConstructor();
        List<KtParameter> primaryParams = new ArrayList<>();
        if (primaryConstructor != null) {
            primaryParams = primaryConstructor.getValueParameters();
        }

        // Generate copy() method
        // The copy method has default parameters for all properties
        if (!primaryParams.isEmpty()) {
            ApiSignature copyMethod = new ApiSignature();
            copyMethod.setApiType(ApiTypeEnum.METHOD);
            copyMethod.setDeclaringClassName(qualifiedName);
            copyMethod.setMethodName("copy");
            copyMethod.setMethodReturnType(qualifiedName);

            // Copy method parameters match primary constructor
            List<String> copyParams = new ArrayList<>();
            for (KtParameter param : primaryParams) {
                String paramType = extractType(param.getTypeReference());
                copyParams.add(paramType);
            }
            copyMethod.setMethodParamList(copyParams);
            copyMethod.setJavaDoc("");
            copyMethod.setBelongedLibrary(librarySignature);
            methods.add(copyMethod);
        }

        // Generate componentN() methods for destructuring
        // One for each primary constructor parameter
        int componentIndex = 1;
        for (KtParameter param : primaryParams) {
            ApiSignature componentMethod = new ApiSignature();
            componentMethod.setApiType(ApiTypeEnum.METHOD);
            componentMethod.setDeclaringClassName(qualifiedName);
            componentMethod.setMethodName("component" + componentIndex);

            String paramType = extractType(param.getTypeReference());
            componentMethod.setMethodReturnType(paramType);
            componentMethod.setMethodParamList(new ArrayList<>());
            componentMethod.setJavaDoc("");
            componentMethod.setBelongedLibrary(librarySignature);
            methods.add(componentMethod);

            componentIndex++;
        }

        // Generate equals() method
        ApiSignature equalsMethod = new ApiSignature();
        equalsMethod.setApiType(ApiTypeEnum.METHOD);
        equalsMethod.setDeclaringClassName(qualifiedName);
        equalsMethod.setMethodName("equals");
        equalsMethod.setMethodReturnType("boolean");
        equalsMethod.setMethodParamList(List.of("java.lang.Object"));
        equalsMethod.setJavaDoc("");
        equalsMethod.setBelongedLibrary(librarySignature);
        methods.add(equalsMethod);

        // Generate hashCode() method
        ApiSignature hashCodeMethod = new ApiSignature();
        hashCodeMethod.setApiType(ApiTypeEnum.METHOD);
        hashCodeMethod.setDeclaringClassName(qualifiedName);
        hashCodeMethod.setMethodName("hashCode");
        hashCodeMethod.setMethodReturnType("int");
        hashCodeMethod.setMethodParamList(new ArrayList<>());
        hashCodeMethod.setJavaDoc("");
        hashCodeMethod.setBelongedLibrary(librarySignature);
        methods.add(hashCodeMethod);

        // Generate toString() method
        ApiSignature toStringMethod = new ApiSignature();
        toStringMethod.setApiType(ApiTypeEnum.METHOD);
        toStringMethod.setDeclaringClassName(qualifiedName);
        toStringMethod.setMethodName("toString");
        toStringMethod.setMethodReturnType("java.lang.String");
        toStringMethod.setMethodParamList(new ArrayList<>());
        toStringMethod.setJavaDoc("");
        toStringMethod.setBelongedLibrary(librarySignature);
        methods.add(toStringMethod);

        return methods;
    }
}

