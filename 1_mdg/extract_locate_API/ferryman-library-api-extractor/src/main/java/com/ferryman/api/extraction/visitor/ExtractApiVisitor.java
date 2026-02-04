package com.ferryman.api.extraction.visitor;

import cn.hutool.core.util.StrUtil;
import com.ferryman.api.extraction.annotation.FrameworkAnnotationProcessor;
import com.ferryman.api.extraction.annotation.LombokAnnotationProcessor;
import com.ferryman.common.entity.ApiSignature;
import com.ferryman.common.enums.ApiTypeEnum;
import com.ferryman.common.util.JDTUtil;
import lombok.Getter;
import lombok.NonNull;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IMember;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.core.dom.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Getter
public class ExtractApiVisitor extends ASTVisitor {
    private final List<ApiSignature> classApiSignatureList;
    private final List<ApiSignature> methodApiSignatureList;
    private final List<ApiSignature> fieldApiSignatureList;
    private final CompilationUnit compilationUnit;

    public ExtractApiVisitor(@NonNull CompilationUnit compilationUnit) {
        this.compilationUnit = compilationUnit;
        this.classApiSignatureList = new ArrayList<>();
        this.methodApiSignatureList = new ArrayList<>();
        this.fieldApiSignatureList = new ArrayList<>();
    }

    @Override
    public boolean visit(TypeDeclaration node) {
        ITypeBinding typeBinding = node.resolveBinding();

        int modifiers = (typeBinding != null) ? typeBinding.getModifiers() : node.getModifiers();
        if (Modifier.isPublic(modifiers)) {
            String packageName = JDTUtil.getPackageName(compilationUnit);
            String qualifiedClassName = typeBinding != null
                    ? typeBinding.getQualifiedName()
                    : packageName + "." + node.getName().getIdentifier();

            ApiSignature apiSignature = new ApiSignature();
            apiSignature.setApiType(ApiTypeEnum.CLASS);
            apiSignature.setTypeName(qualifiedClassName);

            // extract java doc
            String javadoc = getJavadoc(node, typeBinding);
            apiSignature.setJavaDoc(javadoc);

            classApiSignatureList.add(apiSignature);

            // Process Lombok annotations and generate corresponding methods first
            List<FieldDeclaration> fields = Arrays.asList(node.getFields());
            List<ApiSignature> lombokGeneratedMethods = 
                LombokAnnotationProcessor.processLombokAnnotations(node, qualifiedClassName, fields);
            methodApiSignatureList.addAll(lombokGeneratedMethods);

            // Check for default constructor if the class is not an interface
            if (!node.isInterface()) {
                boolean hasConstructor = false;
                for (MethodDeclaration method : node.getMethods()) {
                    if (method.isConstructor()) {
                        hasConstructor = true;
                        break;
                    }
                }

                // Check if Lombok generated any constructor
                boolean lombokGeneratedConstructor = false;
                for (ApiSignature api : lombokGeneratedMethods) {
                    if (api.getApiType() == ApiTypeEnum.METHOD && 
                        api.getMethodName() != null &&
                        api.getMethodName().equals(extractSimpleName(qualifiedClassName))) {
                        lombokGeneratedConstructor = true;
                        break;
                    }
                }

                // If no constructor is found and Lombok didn't generate one, add the default constructor
                if (!hasConstructor && !lombokGeneratedConstructor) {
                    addDefaultConstructor(qualifiedClassName);
                }
            }

            // Process other framework annotations
            List<ApiSignature> frameworkGeneratedApis = 
                FrameworkAnnotationProcessor.processFrameworkAnnotations(node, qualifiedClassName, fields);
            
            // Separate framework-generated APIs by type
            for (ApiSignature frameworkApi : frameworkGeneratedApis) {
                if (frameworkApi.getApiType() == ApiTypeEnum.CLASS) {
                    classApiSignatureList.add(frameworkApi);
                } else if (frameworkApi.getApiType() == ApiTypeEnum.METHOD) {
                    methodApiSignatureList.add(frameworkApi);
                } else if (frameworkApi.getApiType() == ApiTypeEnum.FIELD) {
                    fieldApiSignatureList.add(frameworkApi);
                }
            }

            // Extract inherited APIs from all parent classes and interfaces recursively
            if (typeBinding != null) {
                extractAllInheritedApisRecursively(typeBinding, qualifiedClassName);
            }

            return super.visit(node);
        } else {
            return false;
        }
    }

    @Override
    public boolean visit(RecordDeclaration node) {
        ITypeBinding typeBinding = node.resolveBinding();

        int modifiers = (typeBinding != null) ? typeBinding.getModifiers() : node.getModifiers();
        if (Modifier.isPublic(modifiers)) {
            String packageName = JDTUtil.getPackageName(compilationUnit);
            String qualifiedClassName = typeBinding != null
                    ? typeBinding.getQualifiedName()
                    : packageName + "." + node.getName().getIdentifier();

            ApiSignature apiSignature = new ApiSignature();
            apiSignature.setApiType(ApiTypeEnum.CLASS);

            // extract java doc
            String javadoc = getJavadoc(node, typeBinding);
            apiSignature.setJavaDoc(javadoc);

            apiSignature.setTypeName(qualifiedClassName);
            classApiSignatureList.add(apiSignature);

            // Process Lombok annotations for records (limited support)
            List<FieldDeclaration> fields = new ArrayList<>();
            List<ApiSignature> lombokGeneratedMethods = 
                LombokAnnotationProcessor.processLombokAnnotations(null, qualifiedClassName, fields);
            methodApiSignatureList.addAll(lombokGeneratedMethods);

            // Extract inherited APIs from all parent classes and interfaces recursively
            if (typeBinding != null) {
                extractAllInheritedApisRecursively(typeBinding, qualifiedClassName);
            }

            return super.visit(node);
        } else {
            return false;
        }
    }

    @Override
    public boolean visit(AnnotationTypeDeclaration node) {
        ITypeBinding typeBinding = node.resolveBinding();

        int modifiers = (typeBinding != null) ? typeBinding.getModifiers() : node.getModifiers();
        if (Modifier.isPublic(modifiers)) {
            String packageName = JDTUtil.getPackageName(compilationUnit);
            String qualifiedClassName = typeBinding != null
                    ? typeBinding.getQualifiedName()
                    : packageName + "." + node.getName().getIdentifier();

            ApiSignature apiSignature = new ApiSignature();
            apiSignature.setApiType(ApiTypeEnum.CLASS);

            // extract java doc
            String javadoc = getJavadoc(node, typeBinding);
            apiSignature.setJavaDoc(javadoc);

            apiSignature.setTypeName(qualifiedClassName);
            classApiSignatureList.add(apiSignature);
            return super.visit(node);
        } else {
            return false;
        }
    }

    @Override
    public boolean visit(EnumDeclaration node) {
        ITypeBinding typeBinding = node.resolveBinding();

        int modifiers = (typeBinding != null) ? typeBinding.getModifiers() : node.getModifiers();
        if (Modifier.isPublic(modifiers)) {
            String packageName = JDTUtil.getPackageName(compilationUnit);
            String qualifiedClassName = typeBinding != null
                    ? typeBinding.getQualifiedName()
                    : packageName + "." + node.getName().getIdentifier();

            ApiSignature apiSignature = new ApiSignature();
            apiSignature.setApiType(ApiTypeEnum.CLASS);

            // extract java doc
            String javadoc = getJavadoc(node, typeBinding);
            apiSignature.setJavaDoc(javadoc);

            apiSignature.setTypeName(qualifiedClassName);
            this.classApiSignatureList.add(apiSignature);

            // Process Lombok annotations for enums (limited support)
            List<FieldDeclaration> fields = new ArrayList<>();
            List<ApiSignature> lombokGeneratedMethods = 
                LombokAnnotationProcessor.processLombokAnnotations(null, qualifiedClassName, fields);
            methodApiSignatureList.addAll(lombokGeneratedMethods);

            // Extract inherited APIs from all parent classes and interfaces recursively
            if (typeBinding != null) {
                extractAllInheritedApisRecursively(typeBinding, qualifiedClassName);
            }

            return super.visit(node);
        } else {
            return false;
        }
    }

    @Override
    public boolean visit(MethodDeclaration node) {
        IMethodBinding methodBinding = node.resolveBinding();
        int modifiers = (methodBinding != null) ? methodBinding.getModifiers() : node.getModifiers();
        if (Modifier.isPublic(modifiers)) {
            ApiSignature apiSignature = new ApiSignature();
            String methodName = node.getName().getIdentifier();
            String returnType = getMethodReturnType(node);
            List<String> methodParamList = getMethodParamList(node);

            apiSignature.setApiType(ApiTypeEnum.METHOD);
            apiSignature.setDeclaringClassName(findDeclaringClass(node));
            apiSignature.setMethodName(methodName);
            apiSignature.setMethodReturnType(returnType);
            apiSignature.setMethodParamList(methodParamList);

            // extract java doc
            String javadoc = getJavadoc(node, methodBinding);
            apiSignature.setJavaDoc(javadoc);

            this.methodApiSignatureList.add(apiSignature);
            return super.visit(node);
        } else {
            return false;
        }

    }

    private String getMethodReturnType(MethodDeclaration methodDeclaration) {
        IMethodBinding methodBinding = methodDeclaration.resolveBinding();
        if (methodBinding != null) {
            ITypeBinding returnType = methodBinding.getReturnType();
            if (returnType != null && StrUtil.isNotEmpty(returnType.getQualifiedName())) {
                return returnType.getQualifiedName();
            }
        }
        return methodDeclaration.getReturnType2() == null ? "void" : methodDeclaration.getReturnType2().toString();
    }

    private List<String> getMethodParamList(MethodDeclaration methodDeclaration) {
        IMethodBinding methodBinding = methodDeclaration.resolveBinding();
        if (methodBinding != null) {
            ITypeBinding[] typeBindings = methodBinding.getParameterTypes();
            @SuppressWarnings("unchecked")
            List<SingleVariableDeclaration> params = methodDeclaration.parameters();

            List<String> paramTypes = new ArrayList<>();
            for (int i = 0; i < typeBindings.length; i++) {
                ITypeBinding typeBinding = typeBindings[i];
                if (typeBinding != null && StrUtil.isNotEmpty(typeBinding.getQualifiedName())) {
                    paramTypes.add(typeBinding.getQualifiedName());
                } else {
                    SingleVariableDeclaration sd = params.get(i);
                    paramTypes.add(sd.getType().toString() + (sd.isVarargs() ? "[]" : ""));
                }
            }
            return paramTypes;
        } else {
            @SuppressWarnings("unchecked")
            List<SingleVariableDeclaration> params = methodDeclaration.parameters();
            return params.stream()
                    .map(p -> p.getType().toString() + (p.isVarargs() ? "[]" : ""))
                    .toList();
        }
    }

    @Override
    public boolean visit(FieldDeclaration node) {
        @SuppressWarnings("unchecked")
        List<VariableDeclarationFragment> fragments = node.fragments();

        for (VariableDeclarationFragment f : fragments) {
            IVariableBinding vb = f.resolveBinding();
            int modifiers = (vb != null) ? vb.getModifiers() : node.getModifiers();
            if (Modifier.isPublic(modifiers)) {
                String fieldType = getFieldType(node, f);
                String fieldName = f.getName().getIdentifier();
                String declaringClass = findDeclaringClass(node);

                ApiSignature apiSignature = new ApiSignature();
                apiSignature.setApiType(ApiTypeEnum.FIELD);
                apiSignature.setFieldName(fieldName);
                apiSignature.setTypeName(fieldType);
                apiSignature.setDeclaringClassName(declaringClass);

                // extract java doc
                String javadoc = getJavadoc(node, vb);
                apiSignature.setJavaDoc(javadoc);

                this.fieldApiSignatureList.add(apiSignature);
            }
        }
        return super.visit(node);
    }

    private String getFieldType(FieldDeclaration fieldDeclaration, VariableDeclarationFragment variableDeclarationFragment) {
        Type declaredType = fieldDeclaration.getType();
        IVariableBinding variableBinding = variableDeclarationFragment.resolveBinding();

        if (variableBinding != null) {
            ITypeBinding typeBinding = variableBinding.getType();
            if (typeBinding != null && StrUtil.isNotEmpty(typeBinding.getQualifiedName())) {
                return typeBinding.getQualifiedName();
            }
        }
        return declaredType.toString();
    }

    private static String getJavadoc(BodyDeclaration decl, IBinding binding) {
        String javaDoc = null;
        javaDoc = getJavadocFromBinding(binding);
        if (javaDoc != null) return javaDoc;
        return getJavadocFromAst(decl);
    }

    private static String getJavadocFromAst(BodyDeclaration decl) {
        Javadoc jd = decl.getJavadoc();
        return jd == null ? "" : jd.toString();
    }

    private static String getJavadocFromBinding(IBinding b) {
        if (b == null) return null;
        IJavaElement je = b.getJavaElement();
        if (!(je instanceof IMember)) return null;
        try {
            return ((IMember) je).getAttachedJavadoc(null);
        } catch (JavaModelException e) {
            return null;
        }
    }

    private String findDeclaringClass(ASTNode node) {
        while (node != null) {
            if (node instanceof AbstractTypeDeclaration typeDeclaration) {
                ITypeBinding typeBinding = typeDeclaration.resolveBinding();
                String packageName = JDTUtil.getPackageName(compilationUnit);
                return typeBinding != null
                        ? typeBinding.getQualifiedName()
                        : packageName + "." + typeDeclaration.getName().getIdentifier();
            }
            node = node.getParent();
        }
        return null;
    }

    /**
     * Add default constructor API signature for classes without explicit constructors
     *
     * @param qualifiedClassName The fully qualified name of the class
     */
    private void addDefaultConstructor(String qualifiedClassName) {
        String simpleName = extractSimpleName(qualifiedClassName);

        ApiSignature apiSignature = new ApiSignature();
        apiSignature.setApiType(ApiTypeEnum.METHOD);
        apiSignature.setDeclaringClassName(qualifiedClassName);
        apiSignature.setMethodName(simpleName);
        apiSignature.setMethodReturnType("void");
        apiSignature.setMethodParamList(new ArrayList<>());
        apiSignature.setJavaDoc("");

        this.methodApiSignatureList.add(apiSignature);
    }

    /**
     * Extract simple class name from qualified class name
     */
    private String extractSimpleName(String qualifiedClassName) {
        int lastDotIndex = qualifiedClassName.lastIndexOf('.');
        if (lastDotIndex >= 0) {
            return qualifiedClassName.substring(lastDotIndex + 1);
        }
        return qualifiedClassName;
    }

    /**
     * Generate a unique method signature key for deduplication.
     * The key format is: methodName(paramType1,paramType2,...)
     *
     * @param methodBinding The method binding to generate key for
     * @return The method signature key
     */
    private String generateMethodSignatureKey(IMethodBinding methodBinding) {
        StringBuilder sb = new StringBuilder();
        sb.append(methodBinding.getName());
        sb.append("(");
        ITypeBinding[] paramTypes = methodBinding.getParameterTypes();
        if (paramTypes != null) {
            for (int i = 0; i < paramTypes.length; i++) {
                if (i > 0) {
                    sb.append(",");
                }
                ITypeBinding paramType = paramTypes[i];
                String typeName = (paramType != null) ? paramType.getQualifiedName() : "";
                sb.append(typeName != null ? typeName : "");
            }
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * Generate a unique method signature key from an ApiSignature for deduplication.
     *
     * @param apiSignature The API signature to generate key for
     * @return The method signature key
     */
    private String generateMethodSignatureKey(ApiSignature apiSignature) {
        StringBuilder sb = new StringBuilder();
        sb.append(apiSignature.getMethodName());
        sb.append("(");
        List<String> paramList = apiSignature.getMethodParamList();
        if (paramList != null) {
            for (int i = 0; i < paramList.size(); i++) {
                if (i > 0) {
                    sb.append(",");
                }
                sb.append(paramList.get(i));
            }
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * Check if a type should be excluded from inheritance traversal.
     * Excludes fundamental Java types that are implicitly inherited.
     *
     * @param qualifiedName The fully qualified name of the type
     * @return true if the type should be excluded
     */
    private boolean shouldExcludeType(String qualifiedName) {
        if (qualifiedName == null || qualifiedName.isEmpty()) {
            return true;
        }
        return "java.lang.Object".equals(qualifiedName)
                || "java.lang.Record".equals(qualifiedName)
                || "java.lang.Enum".equals(qualifiedName)
                || "java.lang.annotation.Annotation".equals(qualifiedName);
    }

    /**
     * Extract all inherited APIs from the entire inheritance hierarchy recursively.
     * Uses "first-come-first-served" strategy to keep only the nearest overriding method.
     *
     * @param typeBinding The ITypeBinding of the current type
     * @param currentClassName The fully qualified name of the current class
     */
    private void extractAllInheritedApisRecursively(ITypeBinding typeBinding, String currentClassName) {
        if (typeBinding == null) {
            return;
        }

        // Maps to track already collected methods and fields (for deduplication)
        Map<String, ApiSignature> methodMap = new HashMap<>();
        Map<String, ApiSignature> fieldMap = new HashMap<>();
        // Set to track visited types to avoid infinite loops
        Set<String> visitedTypes = new HashSet<>();

        // Collect all methods and fields declared in the current class for deduplication
        collectCurrentClassMethods(methodMap);
        collectCurrentClassFields(fieldMap);

        // Start recursive traversal from the direct parent class
        ITypeBinding superClass = typeBinding.getSuperclass();
        if (superClass != null && !shouldExcludeType(superClass.getQualifiedName())) {
            collectInheritedApisRecursively(superClass, currentClassName, methodMap, fieldMap, visitedTypes);
        }

        // Traverse all directly implemented interfaces
        ITypeBinding[] interfaces = typeBinding.getInterfaces();
        if (interfaces != null) {
            for (ITypeBinding interfaceBinding : interfaces) {
                collectInheritedApisRecursively(interfaceBinding, currentClassName, methodMap, fieldMap, visitedTypes);
            }
        }
    }

    /**
     * Collect method signatures from the current class being processed.
     * This is used to exclude methods that are already defined in the current class.
     *
     * @param methodMap The map to store method signatures
     */
    private void collectCurrentClassMethods(Map<String, ApiSignature> methodMap) {
        for (ApiSignature apiSignature : this.methodApiSignatureList) {
            if (apiSignature.getApiType() == ApiTypeEnum.METHOD && apiSignature.getMethodName() != null) {
                String key = generateMethodSignatureKey(apiSignature);
                methodMap.put(key, apiSignature);
            }
        }
    }

    /**
     * Collect field signatures from the current class being processed.
     * This is used to exclude fields that are already defined in the current class.
     *
     * @param fieldMap The map to store field names
     */
    private void collectCurrentClassFields(Map<String, ApiSignature> fieldMap) {
        for (ApiSignature apiSignature : this.fieldApiSignatureList) {
            if (apiSignature.getApiType() == ApiTypeEnum.FIELD && apiSignature.getFieldName() != null) {
                fieldMap.put(apiSignature.getFieldName(), apiSignature);
            }
        }
    }

    /**
     * Recursively collect inherited APIs from a parent type and all its ancestors.
     * Uses depth-first search to traverse the entire inheritance hierarchy.
     * 
     * The collection order is: nearest parent first, then ancestors.
     * This ensures that if a method is overridden, we keep the nearest override version.
     *
     * @param parentBinding The ITypeBinding of the parent class or interface
     * @param currentClassName The fully qualified name of the current class
     * @param methodMap Map for method deduplication (methodSignature -> ApiSignature)
     * @param fieldMap Map for field deduplication (fieldName -> ApiSignature)
     * @param visitedTypes Set of already visited type names to avoid cycles
     */
    private void collectInheritedApisRecursively(ITypeBinding parentBinding, String currentClassName,
                                                  Map<String, ApiSignature> methodMap,
                                                  Map<String, ApiSignature> fieldMap,
                                                  Set<String> visitedTypes) {
        if (parentBinding == null) {
            return;
        }

        String parentTypeName = parentBinding.getQualifiedName();

        // Skip if already visited or should be excluded
        if (visitedTypes.contains(parentTypeName) || shouldExcludeType(parentTypeName)) {
            return;
        }

        // Mark as visited
        visitedTypes.add(parentTypeName);

        // FIRST: Collect APIs from the current parent (nearest level)
        // This ensures that overriding methods are collected before ancestor methods
        collectMethodsFromType(parentBinding, currentClassName, methodMap);
        collectFieldsFromType(parentBinding, currentClassName, fieldMap);

        // THEN: Recursively process the parent's superclass (to traverse up the hierarchy)
        ITypeBinding superClass = parentBinding.getSuperclass();
        if (superClass != null && !shouldExcludeType(superClass.getQualifiedName())) {
            collectInheritedApisRecursively(superClass, currentClassName, methodMap, fieldMap, visitedTypes);
        }

        // FINALLY: Recursively process the parent's interfaces
        ITypeBinding[] interfaces = parentBinding.getInterfaces();
        if (interfaces != null) {
            for (ITypeBinding interfaceBinding : interfaces) {
                collectInheritedApisRecursively(interfaceBinding, currentClassName, methodMap, fieldMap, visitedTypes);
            }
        }
    }

    /**
     * Collect public methods from a type binding and add to the method list if not already present.
     *
     * @param typeBinding The type binding to extract methods from
     * @param currentClassName The fully qualified name of the current class
     * @param methodMap Map for method deduplication
     */
    private void collectMethodsFromType(ITypeBinding typeBinding, String currentClassName,
                                        Map<String, ApiSignature> methodMap) {
        IMethodBinding[] declaredMethods = typeBinding.getDeclaredMethods();
        if (declaredMethods == null) {
            return;
        }

        for (IMethodBinding methodBinding : declaredMethods) {
            if (!Modifier.isPublic(methodBinding.getModifiers())) {
                continue;
            }

            String methodKey = generateMethodSignatureKey(methodBinding);

            // Only add if not already present (first-come-first-served for nearest override)
            if (!methodMap.containsKey(methodKey)) {
                ApiSignature apiSignature = ApiSignature.fromMethodBinding(methodBinding);
                if (apiSignature != null) {
                    apiSignature.setDeclaringClassName(currentClassName);
                    String javadoc = getJavadocFromBinding(methodBinding);
                    apiSignature.setJavaDoc(javadoc != null ? javadoc : "");

                    methodMap.put(methodKey, apiSignature);
                    this.methodApiSignatureList.add(apiSignature);
                }
            }
        }
    }

    /**
     * Collect public fields from a type binding and add to the field list if not already present.
     *
     * @param typeBinding The type binding to extract fields from
     * @param currentClassName The fully qualified name of the current class
     * @param fieldMap Map for field deduplication
     */
    private void collectFieldsFromType(ITypeBinding typeBinding, String currentClassName,
                                       Map<String, ApiSignature> fieldMap) {
        IVariableBinding[] declaredFields = typeBinding.getDeclaredFields();
        if (declaredFields == null) {
            return;
        }

        for (IVariableBinding fieldBinding : declaredFields) {
            if (!Modifier.isPublic(fieldBinding.getModifiers()) || !fieldBinding.isField()) {
                continue;
            }

            String fieldName = fieldBinding.getName();

            // Only add if not already present (first-come-first-served)
            if (!fieldMap.containsKey(fieldName)) {
                ApiSignature apiSignature = new ApiSignature();
                apiSignature.setApiType(ApiTypeEnum.FIELD);
                apiSignature.setFieldName(fieldName);

                ITypeBinding fieldType = fieldBinding.getType();
                if (fieldType != null && StrUtil.isNotEmpty(fieldType.getQualifiedName())) {
                    apiSignature.setTypeName(fieldType.getQualifiedName());
                }

                apiSignature.setDeclaringClassName(currentClassName);
                String javadoc = getJavadocFromBinding(fieldBinding);
                apiSignature.setJavaDoc(javadoc != null ? javadoc : "");

                fieldMap.put(fieldName, apiSignature);
                this.fieldApiSignatureList.add(apiSignature);
            }
        }
    }
}
