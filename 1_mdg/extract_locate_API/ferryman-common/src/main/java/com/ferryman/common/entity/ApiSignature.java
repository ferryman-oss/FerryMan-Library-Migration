package com.ferryman.common.entity;

import cn.hutool.core.annotation.Alias;
import cn.hutool.core.collection.CollUtil;
import com.ferryman.common.enums.ApiTypeEnum;
import com.ferryman.common.util.ClassUtil;
import lombok.Getter;
import lombok.Setter;
import org.eclipse.jdt.core.dom.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Getter
@Setter
public class ApiSignature {

    @Alias("api_type")
    private ApiTypeEnum apiType;

    @Alias("type_name")
    private String typeName;

    @Alias("method_name")
    private String methodName;

    @Alias("method_param_list")
    private List<String> methodParamList;

    @Alias("java_doc")
    private String javaDoc;

    @Alias("method_return_type")
    private String methodReturnType;

    @Alias("field_name")
    private String fieldName;

    @Alias("declaring_class_name")
    private String declaringClassName; // the Class type contains this api

    @Alias("belonged_library")
    private String belongedLibrary; // the signature of the library contains this api

    @Override
    public ApiSignature clone() {
        ApiSignature clone;
        try {
            clone = (ApiSignature) super.clone();
        } catch (CloneNotSupportedException e) {
            clone = new ApiSignature();
        }
        clone.setApiType(this.getApiType());
        clone.setTypeName(this.getTypeName());
        clone.setMethodName(this.getMethodName());
        clone.setBelongedLibrary(this.getBelongedLibrary());
        if (this.getMethodParamList() == null) {
            clone.setMethodParamList(null);
        } else {
            clone.setMethodParamList(new ArrayList<>(this.getMethodParamList()));
        }
        clone.setMethodReturnType(this.getMethodReturnType());
        clone.setFieldName(this.getFieldName());
        clone.setDeclaringClassName(this.getDeclaringClassName());

        return clone;
    }

    @Override
    public String toString() {
        ApiTypeEnum apiTypeEnum = this.getApiType();
        switch (apiTypeEnum) {
            case METHOD, CONSTRUCTOR -> {
                StringBuilder sb = new StringBuilder("ApiSignature(")
                        .append("ApiType=").append(apiTypeEnum)
                        .append(", declaringClassName=").append(declaringClassName)
                        .append(", methodName=").append(getMethodName());
                Optional.ofNullable(methodReturnType)
                        .filter(s -> !s.isEmpty())
                        .ifPresent(s -> sb.append(", methodReturnType=").append(s));
                sb.append(", methodParamList=").append(getMethodParamList())
                        .append(")");
                return sb.toString();
            }
            case CLASS -> {
                return "ApiSignature(ApiType=" + apiTypeEnum + ", typeName=" + this.getTypeName() + ")";
            }
            case FIELD -> {
                return "ApiSignature(ApiType=" + apiTypeEnum + ", typeName=" + this.getTypeName() + ", fieldName=" + this.getFieldName() + ")";
            }
            default -> {
                return "ApiSignature(ApiType=" + apiTypeEnum + ", typeName=" + this.getTypeName() + ", methodName=" + this.getMethodName() + ", methodParamList=" + this.getMethodParamList() + ", fieldName=" + this.getFieldName() + ")";
            }
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        ApiSignature that = (ApiSignature) o;
        return apiType == that.apiType && Objects.equals(typeName, that.typeName)
                && Objects.equals(methodName, that.methodName) && CollUtil.isEqualList(methodParamList, that.methodParamList)
                && Objects.equals(fieldName, that.fieldName) && Objects.equals(methodReturnType, that.methodReturnType)
                && Objects.equals(declaringClassName, that.declaringClassName);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(apiType);
        result = 31 * result + Objects.hashCode(apiType);
        result = 31 * result + Objects.hashCode(typeName);
        result = 31 * result + Objects.hashCode(methodName);
        result = 31 * result + (methodParamList == null ? 0 : methodParamList.hashCode());
        result = 31 * result + Objects.hashCode(fieldName);
        result = 31 * result + Objects.hashCode(methodReturnType);
        result = 31 * result + Objects.hashCode(declaringClassName);
        return result;
    }

    public static ApiSignature fromMethodInvocation(MethodInvocation node) {
        IMethodBinding methodBinding = node.resolveMethodBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromSuperMethodInvocation(SuperMethodInvocation node) {
        IMethodBinding methodBinding = node.resolveMethodBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromClassInstanceCreation(ClassInstanceCreation node) {
        IMethodBinding methodBinding = node.resolveConstructorBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromFieldAccess(FieldAccess node) {
        IVariableBinding variableBinding = node.resolveFieldBinding();
        return fromVariableBinding(variableBinding);
    }

    public static ApiSignature fromSuperFieldAccess(SuperFieldAccess node) {
        IVariableBinding variableBinding = node.resolveFieldBinding();
        return fromVariableBinding(variableBinding);
    }

    public static ApiSignature fromQualifiedName(QualifiedName node) {
        IBinding iBinding = node.resolveBinding();
        if (iBinding instanceof ITypeBinding typeBinding) {
            return fromTypeBinding(typeBinding);
        } else if (iBinding instanceof IVariableBinding variableBinding) {
            return fromVariableBinding(variableBinding);
        } else {
            return null;
        }
    }

    public static ApiSignature fromExpressionMethodReference(ExpressionMethodReference node) {
        IMethodBinding methodBinding = node.resolveMethodBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromTypeMethodReference(TypeMethodReference node) {
        IMethodBinding methodBinding = node.resolveMethodBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromSuperMethodReference(SuperMethodReference node) {
        IMethodBinding methodBinding = node.resolveMethodBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromCreationReference(CreationReference node) {
        IMethodBinding methodBinding = node.resolveMethodBinding();
        return fromMethodBinding(methodBinding);
    }

    public static ApiSignature fromSimpleType(SimpleType node) {
        ITypeBinding typeBinding = node.resolveBinding();
        return fromTypeBinding(typeBinding);
    }

    public static ApiSignature fromMarkerAnnotation(MarkerAnnotation node) {
        ITypeBinding typeBinding = node.resolveTypeBinding();
        return fromTypeBinding(typeBinding);
    }

    public static ApiSignature fromSingleMemberAnnotation(SingleMemberAnnotation node) {
        ITypeBinding typeBinding = node.resolveTypeBinding();
        return fromTypeBinding(typeBinding);
    }

    public static ApiSignature fromNormalAnnotation(NormalAnnotation node) {
        ITypeBinding typeBinding = node.resolveTypeBinding();
        return fromTypeBinding(typeBinding);
    }

    public static ApiSignature fromMethodBinding(IMethodBinding methodBinding) {
        if (methodBinding == null) return null;

        ApiSignature apiSignature = new ApiSignature();

        if (methodBinding.isConstructor()) {
            apiSignature.setApiType(ApiTypeEnum.CONSTRUCTOR);
        } else {
            apiSignature.setApiType(ApiTypeEnum.METHOD);
        }

        String methodName = methodBinding.getName();
        apiSignature.setMethodName(methodName);

        ITypeBinding returnType = methodBinding.getReturnType();
        if (returnType != null) {
            apiSignature.setMethodReturnType(ClassUtil.removeGenericType(returnType.getQualifiedName()));
        }

        ITypeBinding declaringClass = methodBinding.getDeclaringClass();
        if (declaringClass != null) {
            apiSignature.setDeclaringClassName(ClassUtil.removeGenericType(declaringClass.getQualifiedName()));
        }

        ITypeBinding[] parameterTypes = methodBinding.getParameterTypes();
        if (parameterTypes != null) {
            List<String> paramList = new ArrayList<>();
            for (ITypeBinding parameterType : parameterTypes) {
                paramList.add(ClassUtil.removeGenericType(parameterType.getQualifiedName()));
            }
            apiSignature.setMethodParamList(paramList);
        }

        return apiSignature;
    }

    public static ApiSignature fromVariableBinding(IVariableBinding variableBinding) {
        if (variableBinding != null && variableBinding.isField()) {
            ApiSignature apiSignature = new ApiSignature();
            apiSignature.setApiType(ApiTypeEnum.FIELD);

            apiSignature.setFieldName(variableBinding.getName());

            ITypeBinding typeBinding = variableBinding.getType();
            if (typeBinding != null) {
                apiSignature.setTypeName(ClassUtil.removeGenericType(typeBinding.getQualifiedName()));
            }

            ITypeBinding declaringClass = variableBinding.getDeclaringClass();
            if (declaringClass != null) {
                apiSignature.setDeclaringClassName(ClassUtil.removeGenericType(declaringClass.getQualifiedName()));
            }
            return apiSignature;
        }
        return null;
    }

    public static ApiSignature fromTypeBinding(ITypeBinding typeBinding) {
        if (typeBinding == null) return null;

        ApiSignature apiSignature = new ApiSignature();
        apiSignature.setApiType(ApiTypeEnum.CLASS);

        apiSignature.setTypeName(ClassUtil.removeGenericType(typeBinding.getQualifiedName()));
        return apiSignature;
    }
}
