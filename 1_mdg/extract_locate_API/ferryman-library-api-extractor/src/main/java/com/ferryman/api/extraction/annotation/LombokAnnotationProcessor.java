package com.ferryman.api.extraction.annotation;

import com.ferryman.common.entity.ApiSignature;
import com.ferryman.common.enums.ApiTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jdt.core.dom.*;

import java.util.*;

/**
 * Processor for Lombok annotations to generate corresponding API signatures
 */
@Slf4j
public class LombokAnnotationProcessor {

    private static final String LOMBOK_PACKAGE = "lombok";
    
    // Lombok annotation names
    private static final String DATA = "Data";
    private static final String GETTER = "Getter";
    private static final String SETTER = "Setter";
    private static final String TO_STRING = "ToString";
    private static final String EQUALS_AND_HASHCODE = "EqualsAndHashCode";
    private static final String NO_ARGS_CONSTRUCTOR = "NoArgsConstructor";
    private static final String ALL_ARGS_CONSTRUCTOR = "AllArgsConstructor";
    private static final String REQUIRED_ARGS_CONSTRUCTOR = "RequiredArgsConstructor";
    private static final String BUILDER = "Builder";
    private static final String SUPER_BUILDER = "SuperBuilder";
    private static final String VALUE = "Value";
    private static final String WITH = "With";
    private static final String ACCESSORS = "Accessors";

    /**
     * Process Lombok annotations on a type declaration and generate corresponding API signatures
     */
    public static List<ApiSignature> processLombokAnnotations(
            TypeDeclaration typeDecl,
            String qualifiedClassName,
            List<FieldDeclaration> fields) {
        
        List<ApiSignature> generatedApis = new ArrayList<>();
        
        if (typeDecl == null || qualifiedClassName == null) {
            return generatedApis;
        }

        // Lombok annotations don't apply to interfaces
        if (typeDecl.isInterface()) {
            return generatedApis;
        }

        ITypeBinding typeBinding = typeDecl.resolveBinding();
        if (typeBinding == null) {
            return generatedApis;
        }

        IAnnotationBinding[] annotations = typeBinding.getAnnotations();
        
        // Parse Accessors configuration
        AccessorsConfig accessorsConfig = parseAccessorsConfig(annotations);
        
        // Collect field information
        List<FieldInfo> fieldInfos = collectFieldInfo(fields, typeBinding);
        
        // Check for class-level Lombok annotations
        boolean hasData = hasAnnotation(annotations, DATA);
        boolean hasValue = hasAnnotation(annotations, VALUE);
        boolean hasGetter = hasAnnotation(annotations, GETTER);
        boolean hasSetter = hasAnnotation(annotations, SETTER);
        boolean hasToString = hasAnnotation(annotations, TO_STRING);
        boolean hasEqualsAndHashCode = hasAnnotation(annotations, EQUALS_AND_HASHCODE);
        boolean hasBuilder = hasAnnotation(annotations, BUILDER);
        boolean hasSuperBuilder = hasAnnotation(annotations, SUPER_BUILDER);
        
        // @Data = @Getter + @Setter + @ToString + @EqualsAndHashCode + @RequiredArgsConstructor
        if (hasData) {
            generatedApis.addAll(processGetterAnnotation(qualifiedClassName, fieldInfos, accessorsConfig, true));
            generatedApis.addAll(processSetterAnnotation(qualifiedClassName, fieldInfos, accessorsConfig, true));
            generatedApis.addAll(processToStringAnnotation(qualifiedClassName, fieldInfos));
            generatedApis.addAll(processEqualsAndHashCodeAnnotation(qualifiedClassName));
            generatedApis.addAll(processRequiredArgsConstructor(qualifiedClassName, fieldInfos));
        }
        
        // @Value = @Getter + @ToString + @EqualsAndHashCode + @AllArgsConstructor + final fields
        if (hasValue) {
            generatedApis.addAll(processGetterAnnotation(qualifiedClassName, fieldInfos, accessorsConfig, true));
            generatedApis.addAll(processToStringAnnotation(qualifiedClassName, fieldInfos));
            generatedApis.addAll(processEqualsAndHashCodeAnnotation(qualifiedClassName));
            generatedApis.addAll(processAllArgsConstructor(qualifiedClassName, fieldInfos));
        }
        
        // @Getter at class level
        if (hasGetter && !hasData && !hasValue) {
            String accessLevel = getAccessLevel(annotations, GETTER);
            if (isPublicOrProtected(accessLevel)) {
                generatedApis.addAll(processGetterAnnotation(qualifiedClassName, fieldInfos, accessorsConfig, true));
            }
        }
        
        // @Setter at class level
        if (hasSetter && !hasData && !hasValue) {
            String accessLevel = getAccessLevel(annotations, SETTER);
            if (isPublicOrProtected(accessLevel)) {
                generatedApis.addAll(processSetterAnnotation(qualifiedClassName, fieldInfos, accessorsConfig, true));
            }
        }
        
        // @ToString
        if (hasToString && !hasData && !hasValue) {
            generatedApis.addAll(processToStringAnnotation(qualifiedClassName, fieldInfos));
        }
        
        // @EqualsAndHashCode
        if (hasEqualsAndHashCode && !hasData && !hasValue) {
            generatedApis.addAll(processEqualsAndHashCodeAnnotation(qualifiedClassName));
        }
        
        // Constructor annotations
        if (hasAnnotation(annotations, NO_ARGS_CONSTRUCTOR)) {
            String accessLevel = getAccessLevel(annotations, NO_ARGS_CONSTRUCTOR);
            if (isPublicOrProtected(accessLevel)) {
                generatedApis.addAll(processNoArgsConstructor(qualifiedClassName));
            }
        }
        
        if (hasAnnotation(annotations, ALL_ARGS_CONSTRUCTOR) && !hasValue) {
            String accessLevel = getAccessLevel(annotations, ALL_ARGS_CONSTRUCTOR);
            if (isPublicOrProtected(accessLevel)) {
                generatedApis.addAll(processAllArgsConstructor(qualifiedClassName, fieldInfos));
            }
        }
        
        if (hasAnnotation(annotations, REQUIRED_ARGS_CONSTRUCTOR) && !hasData) {
            String accessLevel = getAccessLevel(annotations, REQUIRED_ARGS_CONSTRUCTOR);
            if (isPublicOrProtected(accessLevel)) {
                generatedApis.addAll(processRequiredArgsConstructor(qualifiedClassName, fieldInfos));
            }
        }
        
        // @Builder
        if (hasBuilder) {
            generatedApis.addAll(processBuilderAnnotation(qualifiedClassName, fieldInfos));
        }
        
        // @SuperBuilder
        if (hasSuperBuilder) {
            generatedApis.addAll(processSuperBuilderAnnotation(qualifiedClassName, fieldInfos));
        }
        
        // Process field-level annotations
        generatedApis.addAll(processFieldLevelAnnotations(qualifiedClassName, fieldInfos, accessorsConfig, 
                hasData, hasValue, hasGetter, hasSetter));
        
        return generatedApis;
    }

    private static List<FieldInfo> collectFieldInfo(List<FieldDeclaration> fields, ITypeBinding typeBinding) {
        List<FieldInfo> fieldInfos = new ArrayList<>();
        
        for (FieldDeclaration field : fields) {
            int fieldModifiers = field.getModifiers();
            
            // Skip static fields for most Lombok annotations
            if (Modifier.isStatic(fieldModifiers)) {
                continue;
            }
            
            @SuppressWarnings("unchecked")
            List<VariableDeclarationFragment> fragments = field.fragments();
            
            for (VariableDeclarationFragment fragment : fragments) {
                IVariableBinding varBinding = fragment.resolveBinding();
                if (varBinding != null) {
                    FieldInfo fieldInfo = new FieldInfo();
                    fieldInfo.name = fragment.getName().getIdentifier();
                    fieldInfo.type = varBinding.getType() != null ? 
                            varBinding.getType().getQualifiedName() : field.getType().toString();
                    fieldInfo.isFinal = Modifier.isFinal(varBinding.getModifiers());
                    fieldInfo.isStatic = Modifier.isStatic(varBinding.getModifiers());
                    fieldInfo.annotations = varBinding.getAnnotations();
                    
                    fieldInfos.add(fieldInfo);
                }
            }
        }
        
        return fieldInfos;
    }

    private static List<ApiSignature> processFieldLevelAnnotations(
            String qualifiedClassName,
            List<FieldInfo> fieldInfos,
            AccessorsConfig accessorsConfig,
            boolean hasClassData,
            boolean hasClassValue,
            boolean hasClassGetter,
            boolean hasClassSetter) {
        
        List<ApiSignature> apis = new ArrayList<>();
        
        for (FieldInfo field : fieldInfos) {
            if (field.isStatic) {
                continue;
            }
            
            boolean fieldHasGetter = hasAnnotation(field.annotations, GETTER);
            boolean fieldHasSetter = hasAnnotation(field.annotations, SETTER);
            boolean fieldHasWith = hasAnnotation(field.annotations, WITH);
            
            // Field-level @Getter - can override class-level settings
            if (fieldHasGetter) {
                String accessLevel = getAccessLevel(field.annotations, GETTER);
                // Only generate if not already handled by class-level annotation or if overriding with public/protected
                if (!hasClassData && !hasClassValue && !hasClassGetter && isPublicOrProtected(accessLevel)) {
                    apis.add(createGetterMethod(qualifiedClassName, field, accessorsConfig));
                }
            }
            
            // Field-level @Setter - can override class-level settings
            if (fieldHasSetter && !field.isFinal) {
                String accessLevel = getAccessLevel(field.annotations, SETTER);
                // Only generate if not already handled by class-level annotation or if overriding with public/protected
                if (!hasClassData && !hasClassValue && !hasClassSetter && isPublicOrProtected(accessLevel)) {
                    apis.add(createSetterMethod(qualifiedClassName, field, accessorsConfig));
                }
            }
            
            // Field-level @With
            if (fieldHasWith) {
                String accessLevel = getAccessLevel(field.annotations, WITH);
                if (isPublicOrProtected(accessLevel)) {
                    apis.add(createWithMethod(qualifiedClassName, field));
                }
            }
        }
        
        return apis;
    }

    private static List<ApiSignature> processGetterAnnotation(
            String qualifiedClassName,
            List<FieldInfo> fieldInfos,
            AccessorsConfig accessorsConfig,
            boolean classLevel) {
        
        List<ApiSignature> apis = new ArrayList<>();
        
        for (FieldInfo field : fieldInfos) {
            if (field.isStatic) {
                continue;
            }
            
            // Check if field has @Getter(AccessLevel.NONE) which disables getter
            if (classLevel && hasAnnotation(field.annotations, GETTER)) {
                String fieldAccessLevel = getAccessLevel(field.annotations, GETTER);
                if ("NONE".equals(fieldAccessLevel)) {
                    continue;
                }
            }
            
            apis.add(createGetterMethod(qualifiedClassName, field, accessorsConfig));
        }
        
        return apis;
    }

    private static List<ApiSignature> processSetterAnnotation(
            String qualifiedClassName,
            List<FieldInfo> fieldInfos,
            AccessorsConfig accessorsConfig,
            boolean classLevel) {
        
        List<ApiSignature> apis = new ArrayList<>();
        
        for (FieldInfo field : fieldInfos) {
            if (field.isStatic || field.isFinal) {
                continue;
            }
            
            // Check if field has @Setter(AccessLevel.NONE) which disables setter
            if (classLevel && hasAnnotation(field.annotations, SETTER)) {
                String fieldAccessLevel = getAccessLevel(field.annotations, SETTER);
                if ("NONE".equals(fieldAccessLevel)) {
                    continue;
                }
            }
            
            apis.add(createSetterMethod(qualifiedClassName, field, accessorsConfig));
        }
        
        return apis;
    }

    private static ApiSignature createGetterMethod(String qualifiedClassName, FieldInfo field, AccessorsConfig config) {
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        api.setMethodReturnType(field.type);
        
        String methodName;
        if (config.fluent) {
            methodName = field.name;
        } else {
            String fieldName = field.name;
            if (config.prefix != null && config.prefix.length > 0) {
                for (String prefix : config.prefix) {
                    if (fieldName.startsWith(prefix)) {
                        fieldName = fieldName.substring(prefix.length());
                        break;
                    }
                }
            }
            
            // Only use "is" prefix for primitive boolean, not Boolean wrapper
            boolean isPrimitiveBoolean = "boolean".equals(field.type);
            String prefix = isPrimitiveBoolean ? "is" : "get";
            methodName = prefix + capitalize(fieldName);
        }
        
        api.setMethodName(methodName);
        api.setMethodParamList(new ArrayList<>());
        api.setJavaDoc("");
        
        return api;
    }

    private static ApiSignature createSetterMethod(String qualifiedClassName, FieldInfo field, AccessorsConfig config) {
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        
        String methodName;
        if (config.fluent) {
            methodName = field.name;
        } else {
            String fieldName = field.name;
            if (config.prefix != null && config.prefix.length > 0) {
                for (String prefix : config.prefix) {
                    if (fieldName.startsWith(prefix)) {
                        fieldName = fieldName.substring(prefix.length());
                        break;
                    }
                }
            }
            methodName = "set" + capitalize(fieldName);
        }
        
        api.setMethodName(methodName);
        api.setMethodParamList(Collections.singletonList(field.type));
        
        // @Accessors(chain = true) makes setter return this
        if (config.chain) {
            api.setMethodReturnType(qualifiedClassName);
        } else {
            api.setMethodReturnType("void");
        }
        
        api.setJavaDoc("");
        
        return api;
    }

    private static ApiSignature createWithMethod(String qualifiedClassName, FieldInfo field) {
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        api.setMethodName("with" + capitalize(field.name));
        api.setMethodReturnType(qualifiedClassName);
        api.setMethodParamList(Collections.singletonList(field.type));
        api.setJavaDoc("");
        
        return api;
    }

    private static List<ApiSignature> processToStringAnnotation(String qualifiedClassName, List<FieldInfo> fieldInfos) {
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        api.setMethodName("toString");
        api.setMethodReturnType("java.lang.String");
        api.setMethodParamList(new ArrayList<>());
        api.setJavaDoc("");
        
        return Collections.singletonList(api);
    }

    private static List<ApiSignature> processEqualsAndHashCodeAnnotation(String qualifiedClassName) {
        List<ApiSignature> apis = new ArrayList<>();
        
        // equals method
        ApiSignature equalsApi = new ApiSignature();
        equalsApi.setApiType(ApiTypeEnum.METHOD);
        equalsApi.setDeclaringClassName(qualifiedClassName);
        equalsApi.setMethodName("equals");
        equalsApi.setMethodReturnType("boolean");
        equalsApi.setMethodParamList(Collections.singletonList("java.lang.Object"));
        equalsApi.setJavaDoc("");
        apis.add(equalsApi);
        
        // hashCode method
        ApiSignature hashCodeApi = new ApiSignature();
        hashCodeApi.setApiType(ApiTypeEnum.METHOD);
        hashCodeApi.setDeclaringClassName(qualifiedClassName);
        hashCodeApi.setMethodName("hashCode");
        hashCodeApi.setMethodReturnType("int");
        hashCodeApi.setMethodParamList(new ArrayList<>());
        hashCodeApi.setJavaDoc("");
        apis.add(hashCodeApi);
        
        return apis;
    }

    private static List<ApiSignature> processNoArgsConstructor(String qualifiedClassName) {
        String simpleName = extractSimpleName(qualifiedClassName);
        
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        api.setMethodName(simpleName);
        api.setMethodReturnType("void");
        api.setMethodParamList(new ArrayList<>());
        api.setJavaDoc("");
        
        return Collections.singletonList(api);
    }

    private static List<ApiSignature> processAllArgsConstructor(String qualifiedClassName, List<FieldInfo> fieldInfos) {
        String simpleName = extractSimpleName(qualifiedClassName);
        
        List<String> params = new ArrayList<>();
        for (FieldInfo field : fieldInfos) {
            if (!field.isStatic) {
                params.add(field.type);
            }
        }
        
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        api.setMethodName(simpleName);
        api.setMethodReturnType("void");
        api.setMethodParamList(params);
        api.setJavaDoc("");
        
        return Collections.singletonList(api);
    }

    private static List<ApiSignature> processRequiredArgsConstructor(String qualifiedClassName, List<FieldInfo> fieldInfos) {
        String simpleName = extractSimpleName(qualifiedClassName);
        
        List<String> params = new ArrayList<>();
        for (FieldInfo field : fieldInfos) {
            // Include final fields and @NonNull fields
            if (!field.isStatic && (field.isFinal || hasAnnotation(field.annotations, "NonNull"))) {
                params.add(field.type);
            }
        }
        
        // Generate constructor even if params is empty (will be no-args constructor)
        ApiSignature api = new ApiSignature();
        api.setApiType(ApiTypeEnum.METHOD);
        api.setDeclaringClassName(qualifiedClassName);
        api.setMethodName(simpleName);
        api.setMethodReturnType("void");
        api.setMethodParamList(params);
        api.setJavaDoc("");
        
        return Collections.singletonList(api);
    }

    private static List<ApiSignature> processBuilderAnnotation(String qualifiedClassName, List<FieldInfo> fieldInfos) {
        List<ApiSignature> apis = new ArrayList<>();
        
        // static builder() method
        ApiSignature builderMethod = new ApiSignature();
        builderMethod.setApiType(ApiTypeEnum.METHOD);
        builderMethod.setDeclaringClassName(qualifiedClassName);
        builderMethod.setMethodName("builder");
        builderMethod.setMethodReturnType(qualifiedClassName + ".Builder");
        builderMethod.setMethodParamList(new ArrayList<>());
        builderMethod.setJavaDoc("");
        apis.add(builderMethod);
        
        // Builder inner class
        String builderClassName = qualifiedClassName + "$Builder";
        ApiSignature builderClass = new ApiSignature();
        builderClass.setApiType(ApiTypeEnum.CLASS);
        builderClass.setTypeName(builderClassName);
        builderClass.setJavaDoc("");
        apis.add(builderClass);
        
        // Builder setter methods for each field
        for (FieldInfo field : fieldInfos) {
            if (!field.isStatic) {
                ApiSignature fieldMethod = new ApiSignature();
                fieldMethod.setApiType(ApiTypeEnum.METHOD);
                fieldMethod.setDeclaringClassName(builderClassName);
                fieldMethod.setMethodName(field.name);
                fieldMethod.setMethodReturnType(builderClassName);
                fieldMethod.setMethodParamList(Collections.singletonList(field.type));
                fieldMethod.setJavaDoc("");
                apis.add(fieldMethod);
            }
        }
        
        // build() method
        ApiSignature buildMethod = new ApiSignature();
        buildMethod.setApiType(ApiTypeEnum.METHOD);
        buildMethod.setDeclaringClassName(builderClassName);
        buildMethod.setMethodName("build");
        buildMethod.setMethodReturnType(qualifiedClassName);
        buildMethod.setMethodParamList(new ArrayList<>());
        buildMethod.setJavaDoc("");
        apis.add(buildMethod);
        
        return apis;
    }

    private static List<ApiSignature> processSuperBuilderAnnotation(String qualifiedClassName, List<FieldInfo> fieldInfos) {
        // SuperBuilder is similar to Builder but supports inheritance
        // For simplicity, we'll generate similar APIs
        return processBuilderAnnotation(qualifiedClassName, fieldInfos);
    }

    private static boolean hasAnnotation(IAnnotationBinding[] annotations, String annotationName) {
        if (annotations == null) {
            return false;
        }
        
        for (IAnnotationBinding annotation : annotations) {
            ITypeBinding annotationType = annotation.getAnnotationType();
            if (annotationType != null) {
                String qualifiedName = annotationType.getQualifiedName();
                String simpleName = annotationType.getName();
                
                if (qualifiedName.equals(LOMBOK_PACKAGE + "." + annotationName) || 
                    simpleName.equals(annotationName)) {
                    return true;
                }
            }
        }
        
        return false;
    }

    private static String getAccessLevel(IAnnotationBinding[] annotations, String annotationName) {
        if (annotations == null) {
            return "PUBLIC";
        }
        
        for (IAnnotationBinding annotation : annotations) {
            ITypeBinding annotationType = annotation.getAnnotationType();
            if (annotationType != null) {
                String qualifiedName = annotationType.getQualifiedName();
                String simpleName = annotationType.getName();
                
                if (qualifiedName.equals(LOMBOK_PACKAGE + "." + annotationName) || 
                    simpleName.equals(annotationName)) {
                    
                    // Try to get 'value' or 'access' parameter
                    IMemberValuePairBinding[] pairs = annotation.getAllMemberValuePairs();
                    for (IMemberValuePairBinding pair : pairs) {
                        String memberName = pair.getName();
                        if ("value".equals(memberName) || "access".equals(memberName)) {
                            Object value = pair.getValue();
                            if (value != null) {
                                String valueStr = value.toString();
                                // Extract AccessLevel enum value
                                if (valueStr.contains("PUBLIC")) return "PUBLIC";
                                if (valueStr.contains("PROTECTED")) return "PROTECTED";
                                if (valueStr.contains("PACKAGE")) return "PACKAGE";
                                if (valueStr.contains("PRIVATE")) return "PRIVATE";
                                if (valueStr.contains("NONE")) return "NONE";
                            }
                        }
                    }
                }
            }
        }
        
        return "PUBLIC"; // Default access level
    }

    private static boolean isPublicOrProtected(String accessLevel) {
        return "PUBLIC".equals(accessLevel) || "PROTECTED".equals(accessLevel);
    }

    private static AccessorsConfig parseAccessorsConfig(IAnnotationBinding[] annotations) {
        AccessorsConfig config = new AccessorsConfig();
        
        if (annotations == null) {
            return config;
        }
        
        for (IAnnotationBinding annotation : annotations) {
            ITypeBinding annotationType = annotation.getAnnotationType();
            if (annotationType != null) {
                String qualifiedName = annotationType.getQualifiedName();
                String simpleName = annotationType.getName();
                
                if (qualifiedName.equals(LOMBOK_PACKAGE + "." + ACCESSORS) || 
                    simpleName.equals(ACCESSORS)) {
                    
                    IMemberValuePairBinding[] pairs = annotation.getAllMemberValuePairs();
                    for (IMemberValuePairBinding pair : pairs) {
                        String memberName = pair.getName();
                        Object value = pair.getValue();
                        
                        if ("fluent".equals(memberName) && value instanceof Boolean) {
                            config.fluent = (Boolean) value;
                        } else if ("chain".equals(memberName) && value instanceof Boolean) {
                            config.chain = (Boolean) value;
                        } else if ("prefix".equals(memberName) && value instanceof Object[]) {
                            Object[] prefixArray = (Object[]) value;
                            config.prefix = new String[prefixArray.length];
                            for (int i = 0; i < prefixArray.length; i++) {
                                config.prefix[i] = prefixArray[i].toString();
                            }
                        }
                    }
                }
            }
        }
        
        return config;
    }

    private static String capitalize(String str) {
        if (str == null || str.isEmpty()) {
            return str;
        }
        return str.substring(0, 1).toUpperCase() + str.substring(1);
    }

    private static String extractSimpleName(String qualifiedClassName) {
        int lastDot = qualifiedClassName.lastIndexOf('.');
        if (lastDot >= 0) {
            return qualifiedClassName.substring(lastDot + 1);
        }
        return qualifiedClassName;
    }

    private static class FieldInfo {
        String name;
        String type;
        boolean isFinal;
        boolean isStatic;
        IAnnotationBinding[] annotations;
    }

    private static class AccessorsConfig {
        boolean fluent = false;
        boolean chain = false;
        String[] prefix = new String[0];
    }
}

