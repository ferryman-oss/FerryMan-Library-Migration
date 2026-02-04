package com.ferryman.api.location.slicing;

import com.ferryman.api.location.property.ClassProperty;
import com.ferryman.api.location.property.MethodProperty;
import com.ferryman.api.location.property.PropertyExtractor;
import com.ferryman.common.util.ClassUtil;
import com.ferryman.common.util.SootUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import soot.Scene;
import soot.SootClass;
import soot.SootMethod;
import soot.Type;

import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public class ForwardAndBackwardSlicer {
    private static final Logger log = LoggerFactory.getLogger(ForwardAndBackwardSlicer.class);

    public static Set<Integer> slicing(File javaCodeFile, List<File> jarFileList, List<Integer> startLineNumberList) {
        Set<Integer> taintedLineNumberSet = new TreeSet<>(startLineNumberList);

        MethodProperty targetMethodProperty = getMethodPropertyContainTargetLine(javaCodeFile, startLineNumberList.get(0));
        if (targetMethodProperty == null) return taintedLineNumberSet;

        // init the soot environment
        SootUtil.initializeSoot(jarFileList);

        SootMethod sootMethod = getTargetSootMethod(targetMethodProperty);
        if (sootMethod == null) {
            log.warn("{} can not find soot method.", targetMethodProperty);
            return taintedLineNumberSet;
        }

        ForwardDataFlowAnalyzer forwardDataFlowAnalyzer = new ForwardDataFlowAnalyzer(startLineNumberList, sootMethod);
        List<Integer> forwardTaintedLineNumberList = forwardDataFlowAnalyzer.taintAnalysis();

        BackwardDataFlowAnalyzer backwardDataFlowAnalyzer = new BackwardDataFlowAnalyzer(startLineNumberList, sootMethod);
        List<Integer> backwardTaintedLineNumberList = backwardDataFlowAnalyzer.taintAnalysis();

        taintedLineNumberSet.addAll(forwardTaintedLineNumberList);
        taintedLineNumberSet.addAll(backwardTaintedLineNumberList);
        return taintedLineNumberSet;
    }

    private static SootMethod getTargetSootMethod(MethodProperty methodProperty) {
        String belongedClassName = methodProperty.getBelongedClassName();
        SootClass sootClass = Scene.v().getSootClass(belongedClassName);
        return getSootMethodByProperty(sootClass, methodProperty);
    }

    private static SootMethod getSootMethodByProperty(SootClass sootClass, MethodProperty methodProperty) {
        List<SootMethod> methods = sootClass.getMethods();
        for (SootMethod sootMethod : methods) {
            if (isEqual(sootMethod, methodProperty)) {
                return sootMethod;
            }
        }
        return null;
    }


    private static MethodProperty getMethodPropertyContainTargetLine(File javaCodeFile, Integer lineNumber) {
        List<ClassProperty> classPropertyList = PropertyExtractor.getFileProperties(javaCodeFile);
        for (ClassProperty classProperty : classPropertyList) {
            List<MethodProperty> methodPropertyList = classProperty.getMethodPropertyList();
            for (MethodProperty methodProperty : methodPropertyList) {
                if (methodProperty.getStartLineNumber() <= lineNumber && lineNumber <= methodProperty.getEndLineNumber()) {
                    return methodProperty;
                }
            }
        }
        return null;
    }

    private static boolean isEqual(SootMethod sootMethod, MethodProperty methodProperty) {
        String targetMethodName = methodProperty.getMethodName();
        List<String> targetParameters = methodProperty.getParameters();

        if (methodProperty.isConstructor()) {
            String className = sootMethod.getDeclaringClass().getName().replaceAll("\\$", ".");
            if (!Objects.equals(targetMethodName, ClassUtil.getSimpleClassName(className))) {
                return false;
            }
        } else {
            if (!Objects.equals(targetMethodName, sootMethod.getName())) {
                return false;
            }
        }

        if (targetParameters.size() != sootMethod.getParameterCount()) return false;

        List<Type> parameterTypes = sootMethod.getParameterTypes();

        for (int i = 0; i < targetParameters.size(); i++) {
            String targetSimpleParamClassName = ClassUtil.getSimpleClassName(targetParameters.get(i));
            String actualClassName = parameterTypes.get(i).toQuotedString().replaceAll("\\$", ".");
            String actualSimpleClassName = ClassUtil.getSimpleClassName(actualClassName);
            if (!Objects.equals(targetSimpleParamClassName, actualSimpleClassName)) return false;
        }
        return true;
    }
}
