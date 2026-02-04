package com.ferryman.api.extraction.annotation;

import com.ferryman.common.entity.ApiSignature;
import com.ferryman.common.enums.ApiTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jdt.core.dom.*;

import java.util.*;

/**
 * Processor for various framework annotations that generate code at compile time
 * Handles AutoValue, Immutables, and other annotation processing frameworks
 */
@Slf4j
public class FrameworkAnnotationProcessor {

    // AutoValue (Google)
    private static final String AUTO_VALUE = "AutoValue";
    private static final String AUTO_VALUE_PACKAGE = "com.google.auto.value";
    
    // Immutables
    private static final String IMMUTABLE = "Immutable";
    private static final String IMMUTABLES_PACKAGE = "org.immutables.value";
    
    /**
     * Process framework annotations and generate corresponding API signatures
     */
    public static List<ApiSignature> processFrameworkAnnotations(
            TypeDeclaration typeDecl,
            String qualifiedClassName,
            List<FieldDeclaration> fields) {
        
        List<ApiSignature> generatedApis = new ArrayList<>();
        
        if (typeDecl == null || qualifiedClassName == null) {
            return generatedApis;
        }

        ITypeBinding typeBinding = typeDecl.resolveBinding();
        if (typeBinding == null) {
            return generatedApis;
        }

        IAnnotationBinding[] annotations = typeBinding.getAnnotations();
        
        // Check for AutoValue
        if (hasAutoValueAnnotation(annotations)) {
            generatedApis.addAll(processAutoValue(typeDecl, qualifiedClassName, fields));
        }
        
        // Check for Immutables
        if (hasImmutablesAnnotation(annotations)) {
            generatedApis.addAll(processImmutables(typeDecl, qualifiedClassName, fields));
        }
        
        return generatedApis;
    }

    /**
     * Process AutoValue annotation
     * AutoValue generates an implementation class with:
     * - Constructor based on abstract methods
     * - equals(), hashCode(), toString()
     * - Getter methods are the abstract methods themselves
     */
    private static List<ApiSignature> processAutoValue(
            TypeDeclaration typeDecl,
            String qualifiedClassName,
            List<FieldDeclaration> fields) {
        
        List<ApiSignature> apis = new ArrayList<>();
        
        // AutoValue generates a subclass (usually AutoValue_ClassName)
        // But the public API is through the abstract class itself
        // So we need to ensure abstract methods are captured (which they should be by normal visitor)
        
        // AutoValue provides static builder if @AutoValue.Builder is present
        boolean hasBuilder = hasAutoValueBuilder(typeDecl);
        
        if (hasBuilder) {
            // Generate builder() method
            ApiSignature builderMethod = new ApiSignature();
            builderMethod.setApiType(ApiTypeEnum.METHOD);
            builderMethod.setDeclaringClassName(qualifiedClassName);
            builderMethod.setMethodName("builder");
            builderMethod.setMethodReturnType(qualifiedClassName + ".Builder");
            builderMethod.setMethodParamList(new ArrayList<>());
            builderMethod.setJavaDoc("");
            apis.add(builderMethod);
            
            // Note: The actual builder methods are typically defined in nested abstract class
            // which should be captured by the normal visitor
        }
        
        return apis;
    }

    /**
     * Process Immutables annotation
     * Immutables generates an implementation class with:
     * - Builder pattern
     * - Immutable implementation
     * - equals(), hashCode(), toString()
     */
    private static List<ApiSignature> processImmutables(
            TypeDeclaration typeDecl,
            String qualifiedClassName,
            List<FieldDeclaration> fields) {
        
        List<ApiSignature> apis = new ArrayList<>();
        
        // Immutables typically generates ImmutableXxx class
        String simpleName = extractSimpleName(qualifiedClassName);
        String immutableClassName = qualifiedClassName.substring(0, qualifiedClassName.lastIndexOf('.') + 1) 
                + "Immutable" + simpleName;
        
        // Add the generated immutable class
        ApiSignature immutableClass = new ApiSignature();
        immutableClass.setApiType(ApiTypeEnum.CLASS);
        immutableClass.setTypeName(immutableClassName);
        immutableClass.setJavaDoc("");
        apis.add(immutableClass);
        
        // Collect abstract methods (properties)
        List<MethodInfo> properties = collectAbstractMethods(typeDecl);
        
        // builder() static method
        ApiSignature builderMethod = new ApiSignature();
        builderMethod.setApiType(ApiTypeEnum.METHOD);
        builderMethod.setDeclaringClassName(immutableClassName);
        builderMethod.setMethodName("builder");
        builderMethod.setMethodReturnType(immutableClassName + ".Builder");
        builderMethod.setMethodParamList(new ArrayList<>());
        builderMethod.setJavaDoc("");
        apis.add(builderMethod);
        
        // of() static factory method (if all properties are required)
        if (!properties.isEmpty()) {
            ApiSignature ofMethod = new ApiSignature();
            ofMethod.setApiType(ApiTypeEnum.METHOD);
            ofMethod.setDeclaringClassName(immutableClassName);
            ofMethod.setMethodName("of");
            ofMethod.setMethodReturnType(immutableClassName);
            
            List<String> params = new ArrayList<>();
            for (MethodInfo prop : properties) {
                params.add(prop.returnType);
            }
            ofMethod.setMethodParamList(params);
            ofMethod.setJavaDoc("");
            apis.add(ofMethod);
        }
        
        // Builder class
        String builderClassName = immutableClassName + "$Builder";
        ApiSignature builderClass = new ApiSignature();
        builderClass.setApiType(ApiTypeEnum.CLASS);
        builderClass.setTypeName(builderClassName);
        builderClass.setJavaDoc("");
        apis.add(builderClass);
        
        // Builder methods for each property
        for (MethodInfo prop : properties) {
            ApiSignature propMethod = new ApiSignature();
            propMethod.setApiType(ApiTypeEnum.METHOD);
            propMethod.setDeclaringClassName(builderClassName);
            propMethod.setMethodName(prop.name);
            propMethod.setMethodReturnType(builderClassName);
            propMethod.setMethodParamList(Collections.singletonList(prop.returnType));
            propMethod.setJavaDoc("");
            apis.add(propMethod);
        }
        
        // build() method
        ApiSignature buildMethod = new ApiSignature();
        buildMethod.setApiType(ApiTypeEnum.METHOD);
        buildMethod.setDeclaringClassName(builderClassName);
        buildMethod.setMethodName("build");
        buildMethod.setMethodReturnType(immutableClassName);
        buildMethod.setMethodParamList(new ArrayList<>());
        buildMethod.setJavaDoc("");
        apis.add(buildMethod);
        
        // withXxx() methods on the immutable class
        for (MethodInfo prop : properties) {
            ApiSignature withMethod = new ApiSignature();
            withMethod.setApiType(ApiTypeEnum.METHOD);
            withMethod.setDeclaringClassName(immutableClassName);
            withMethod.setMethodName("with" + capitalize(prop.name));
            withMethod.setMethodReturnType(immutableClassName);
            withMethod.setMethodParamList(Collections.singletonList(prop.returnType));
            withMethod.setJavaDoc("");
            apis.add(withMethod);
        }
        
        // equals(), hashCode(), toString()
        apis.addAll(generateStandardMethods(immutableClassName));
        
        return apis;
    }

    private static List<MethodInfo> collectAbstractMethods(TypeDeclaration typeDecl) {
        List<MethodInfo> methods = new ArrayList<>();
        
        for (MethodDeclaration method : typeDecl.getMethods()) {
            int modifiers = method.getModifiers();
            
            // Only abstract methods with no parameters
            if (Modifier.isAbstract(modifiers) && 
                Modifier.isPublic(modifiers) &&
                method.parameters().isEmpty() &&
                method.getReturnType2() != null) {
                
                MethodInfo info = new MethodInfo();
                info.name = method.getName().getIdentifier();
                
                IMethodBinding binding = method.resolveBinding();
                if (binding != null && binding.getReturnType() != null) {
                    info.returnType = binding.getReturnType().getQualifiedName();
                } else {
                    info.returnType = method.getReturnType2().toString();
                }
                
                methods.add(info);
            }
        }
        
        return methods;
    }

    private static List<ApiSignature> generateStandardMethods(String qualifiedClassName) {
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
        
        // toString method
        ApiSignature toStringApi = new ApiSignature();
        toStringApi.setApiType(ApiTypeEnum.METHOD);
        toStringApi.setDeclaringClassName(qualifiedClassName);
        toStringApi.setMethodName("toString");
        toStringApi.setMethodReturnType("java.lang.String");
        toStringApi.setMethodParamList(new ArrayList<>());
        toStringApi.setJavaDoc("");
        apis.add(toStringApi);
        
        return apis;
    }

    private static boolean hasAutoValueAnnotation(IAnnotationBinding[] annotations) {
        if (annotations == null) {
            return false;
        }
        
        for (IAnnotationBinding annotation : annotations) {
            ITypeBinding annotationType = annotation.getAnnotationType();
            if (annotationType != null) {
                String qualifiedName = annotationType.getQualifiedName();
                String simpleName = annotationType.getName();
                
                if (qualifiedName.startsWith(AUTO_VALUE_PACKAGE) && simpleName.equals(AUTO_VALUE)) {
                    return true;
                }
            }
        }
        
        return false;
    }

    private static boolean hasImmutablesAnnotation(IAnnotationBinding[] annotations) {
        if (annotations == null) {
            return false;
        }
        
        for (IAnnotationBinding annotation : annotations) {
            ITypeBinding annotationType = annotation.getAnnotationType();
            if (annotationType != null) {
                String qualifiedName = annotationType.getQualifiedName();
                String simpleName = annotationType.getName();
                
                if (qualifiedName.startsWith(IMMUTABLES_PACKAGE) && 
                    (simpleName.equals(IMMUTABLE) || simpleName.contains("Immutable"))) {
                    return true;
                }
            }
        }
        
        return false;
    }

    private static boolean hasAutoValueBuilder(TypeDeclaration typeDecl) {
        // Check for nested @AutoValue.Builder class
        for (TypeDeclaration nested : typeDecl.getTypes()) {
            ITypeBinding nestedBinding = nested.resolveBinding();
            if (nestedBinding != null) {
                IAnnotationBinding[] nestedAnnotations = nestedBinding.getAnnotations();
                for (IAnnotationBinding annotation : nestedAnnotations) {
                    ITypeBinding annotationType = annotation.getAnnotationType();
                    if (annotationType != null) {
                        String qualifiedName = annotationType.getQualifiedName();
                        if (qualifiedName.equals(AUTO_VALUE_PACKAGE + ".AutoValue$Builder") ||
                            qualifiedName.contains("AutoValue.Builder")) {
                            return true;
                        }
                    }
                }
            }
        }
        
        return false;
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

    private static class MethodInfo {
        String name;
        String returnType;
    }
}

