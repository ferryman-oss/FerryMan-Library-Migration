package com.ferryman.api.location.locator.api.visitor;

import com.ferryman.api.location.locator.api.ApiCallSitePoint;
import com.ferryman.common.entity.ApiSignature;
import com.ferryman.common.util.ClassUtil;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import org.eclipse.jdt.core.dom.*;

import java.util.*;

public class LocateApiCallSitePointVisitor extends ASTVisitor {
    private final CompilationUnit compilationUnit;
    private final Map<String, List<String>> libraryClassNameMap;

    // the line number of the import statements that include the library API
    @Getter
    private final Set<Integer> importStatementLineNumberSet;

    // the line number of the other statements (exclude import statements) that include the library API
    @Getter
    private final Set<Integer> callSiteLineNumberSet;

    // list of library api call site points in a single java code file
    @Getter
    private final List<ApiCallSitePoint> apiCallSitePointList;

    public LocateApiCallSitePointVisitor(CompilationUnit compilationUnit, Map<String, List<String>> libraryClassNameMap) {
        this.compilationUnit = compilationUnit;
        this.libraryClassNameMap = libraryClassNameMap;
        this.callSiteLineNumberSet = new TreeSet<>();
        this.importStatementLineNumberSet = new TreeSet<>();
        this.apiCallSitePointList = new ArrayList<>();
    }

    @Override
    public boolean visit(ImportDeclaration node) {
        String qualifiedName = node.getName().getFullyQualifiedName();
        CheckResult checkResult = isLibraryClassName(qualifiedName);
        if (checkResult.getCheckStatus()) {
            int startLine = compilationUnit.getLineNumber(node.getStartPosition());
            int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
            for (int i = startLine; i <= endLine; i++) {
                importStatementLineNumberSet.add(i);
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(MethodInvocation node) {
        IMethodBinding mb = node.resolveMethodBinding();
        if (mb != null) {
            String className = ClassUtil.removeGenericType(mb.getDeclaringClass().getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromMethodInvocation(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(SuperMethodInvocation node) {
        IMethodBinding mb = node.resolveMethodBinding();
        if (mb != null) {
            String className = ClassUtil.removeGenericType(mb.getDeclaringClass().getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromSuperMethodInvocation(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }


    @Override
    public boolean visit(ClassInstanceCreation node) {
        IMethodBinding cb = node.resolveConstructorBinding();
        ITypeBinding type = cb != null ? cb.getDeclaringClass()
                : (node.getType() != null ? node.getType().resolveBinding() : null);
        if (type != null) {
            String className = ClassUtil.removeGenericType(type.getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromClassInstanceCreation(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(FieldAccess node) {
        IVariableBinding vb = node.resolveFieldBinding();
        if (vb != null && vb.isField()) {
            if (vb.getDeclaringClass() != null) {
                String className = ClassUtil.removeGenericType(vb.getDeclaringClass().getQualifiedName());
                CheckResult checkResult = isLibraryClassName(className);
                if (checkResult.getCheckStatus()) {
                    int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                    int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                    for (int i = startLine; i <= endLine; i++) {
                        callSiteLineNumberSet.add(i);
                    }
                    ApiSignature apiSignature = ApiSignature.fromFieldAccess(node);
                    if (apiSignature != null) {
                        apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                        ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                        apiCallSitePointList.add(apiCallSitePoint);
                    }
                }
            }

        }
        return super.visit(node);
    }

    @Override
    public boolean visit(SuperFieldAccess node) {
        IVariableBinding vb = node.resolveFieldBinding();
        if (vb != null && vb.isField() && vb.getDeclaringClass() != null) {
            String className = ClassUtil.removeGenericType(vb.getDeclaringClass().getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromSuperFieldAccess(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(QualifiedName node) {
        IBinding b = node.resolveBinding();
        if (b instanceof IVariableBinding vb) {
            if (vb.isField()) {
                if (vb.getDeclaringClass() != null) {
                    String className = ClassUtil.removeGenericType(vb.getDeclaringClass().getQualifiedName());
                    CheckResult checkResult = isLibraryClassName(className);
                    if (checkResult.getCheckStatus()) {
                        int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                        int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                        for (int i = startLine; i <= endLine; i++) {
                            callSiteLineNumberSet.add(i);
                        }
                        ApiSignature apiSignature = ApiSignature.fromQualifiedName(node);
                        if (apiSignature != null) {
                            apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                            ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                            apiCallSitePointList.add(apiCallSitePoint);
                        }
                    }
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(ExpressionMethodReference node) {
        IMethodBinding mb = node.resolveMethodBinding();
        if (mb != null) {
            String className = ClassUtil.removeGenericType(mb.getDeclaringClass().getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromExpressionMethodReference(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(TypeMethodReference node) {
        IMethodBinding mb = node.resolveMethodBinding();
        if (mb != null) {
            String className = ClassUtil.removeGenericType(mb.getDeclaringClass().getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromTypeMethodReference(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(SuperMethodReference node) {
        IMethodBinding mb = node.resolveMethodBinding();
        if (mb != null) {
            String className = ClassUtil.removeGenericType(mb.getDeclaringClass().getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromSuperMethodReference(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(CreationReference node) {
        IMethodBinding mb = node.resolveMethodBinding();
        ITypeBinding type = (mb != null) ? mb.getDeclaringClass()
                : (node.getType() != null ? node.getType().resolveBinding() : null);
        if (type != null) {
            String className = ClassUtil.removeGenericType(type.getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromCreationReference(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(SimpleType node) {
        ITypeBinding typeBinding = node.resolveBinding();
        if (typeBinding != null) {
            String className = ClassUtil.removeGenericType(typeBinding.getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromSimpleType(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }

        return super.visit(node);
    }

    @Override
    public boolean visit(MarkerAnnotation node) {
        ITypeBinding typeBinding = node.resolveTypeBinding();
        if (typeBinding != null) {
            String className = ClassUtil.removeGenericType(typeBinding.getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromMarkerAnnotation(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(SingleMemberAnnotation node) {
        ITypeBinding typeBinding = node.resolveTypeBinding();
        if (typeBinding != null) {
            String className = ClassUtil.removeGenericType(typeBinding.getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromSingleMemberAnnotation(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(NormalAnnotation node) {
        ITypeBinding typeBinding = node.resolveTypeBinding();
        if (typeBinding != null) {
            String className = ClassUtil.removeGenericType(typeBinding.getQualifiedName());
            CheckResult checkResult = isLibraryClassName(className);
            if (checkResult.getCheckStatus()) {
                int startLine = compilationUnit.getLineNumber(node.getStartPosition());
                int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
                for (int i = startLine; i <= endLine; i++) {
                    callSiteLineNumberSet.add(i);
                }
                ApiSignature apiSignature = ApiSignature.fromNormalAnnotation(node);
                if (apiSignature != null) {
                    apiSignature.setBelongedLibrary(checkResult.getLibrarySignature());
                    ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
                    apiCallSitePointList.add(apiCallSitePoint);
                }
            }
        }
        return super.visit(node);
    }

    //@Override
//    public boolean visit(SimpleName node) {
//        IBinding binding = node.resolveBinding();
//        if (binding instanceof IVariableBinding vb) {
//            if (vb.isField()) {
//                if (vb.getDeclaringClass() != null) {
//                    String className = ClassUtil.removeGenericType(vb.getDeclaringClass().getQualifiedName());
//                    if (isLibraryClassName(className)) {
//                        int startLine = compilationUnit.getLineNumber(node.getStartPosition());
//                        int endLine = compilationUnit.getLineNumber(node.getStartPosition() + node.getLength() - 1);
//                        for (int i = startLine; i <= endLine; i++) {
//                            callSiteLineNumberSet.add(i);
//                        }
//                        ApiSignature apiSignature = ApiSignature.fromSimpleName(node);
//                        ApiCallSitePoint apiCallSitePoint = new ApiCallSitePoint(apiSignature, startLine);
//                        apiCallSitePointList.add(apiCallSitePoint);
//                    }
//                }
//            }
//        }
//        return super.visit(node);
//    }

    private CheckResult isLibraryClassName(String actualClassName) {
        actualClassName = ClassUtil.removeGenericType(actualClassName);
        for (Map.Entry<String, List<String>> entry : libraryClassNameMap.entrySet()) {
            String librarySignature = entry.getKey();
            Set<String> libraryClassNameSet = new HashSet<>(entry.getValue());

            if (libraryClassNameSet.contains(actualClassName)) return CheckResult.success(librarySignature);
            for (String targetClassName : libraryClassNameSet) {
                if (ClassUtil.isPrefix(actualClassName, targetClassName)) return CheckResult.success(librarySignature);
            }

            if (ClassUtil.isStaticImportName(actualClassName)) {
                actualClassName = ClassUtil.removeLastClassName(actualClassName);
                if (libraryClassNameSet.contains(actualClassName)) return CheckResult.success(librarySignature);
                for (String targetClassName : libraryClassNameSet) {
                    if (ClassUtil.isPrefix(actualClassName, targetClassName))
                        return CheckResult.success(librarySignature);
                }
            }
        }
        return CheckResult.fail();
    }

    @Data
    @Builder
    static class CheckResult {
        private Boolean checkStatus;
        private String librarySignature;

        public static CheckResult success(String librarySignature) {
            return CheckResult.builder().checkStatus(true).librarySignature(librarySignature).build();
        }

        public static CheckResult fail() {
            return CheckResult.builder().checkStatus(false).librarySignature(null).build();
        }
    }
}
