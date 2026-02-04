
package com.ferryman.api.location.slicing;

import soot.*;
import soot.jimple.BinopExpr;
import soot.jimple.InvokeExpr;
import soot.jimple.internal.*;
import soot.toolkits.graph.ExceptionalUnitGraph;
import soot.toolkits.graph.UnitGraph;

import java.util.*;

public class ForwardDataFlowAnalyzer extends DataFlowAnalyzer {
    private Set<FlowAbstraction> allFlowAbstractionSet; // all the flow abstraction for taint analysis

    public ForwardDataFlowAnalyzer(List<Integer> lineNumbers, SootMethod sootMethod) {
        super(sootMethod, lineNumbers);
    }

    public List<Integer> taintAnalysis() {
        if (allFlowAbstractionSet == null) {
            this.allFlowAbstractionSet = new HashSet<>();
            try {
                this.doAnalysis();
            } catch (Exception ignored) {
            }
        }

        Set<Integer> lineNumberSet = new HashSet<>(super.startLineNumberList);
        for (FlowAbstraction flowAbstraction : allFlowAbstractionSet) {
            Unit source = flowAbstraction.getSource();
            if (source != null) {
                int sourceLine = source.getJavaSourceStartLineNumber();
                if (sourceLine > 0) {
                    lineNumberSet.add(sourceLine);
                }
            }
            SootField field = flowAbstraction.getField();
            if (field != null) {
                int sourceLine = field.getJavaSourceStartLineNumber();
                if (sourceLine > 0) {
                    lineNumberSet.add(sourceLine);
                }
            }
        }

        for (SootField sootField : taintedSootFieldSet) {
            int sourceLine = sootField.getJavaSourceStartLineNumber();
            if (sourceLine > 0) {
                lineNumberSet.add(sourceLine);
            }
        }

        List<Integer> lineNumberList = new ArrayList<>(lineNumberSet);
        lineNumberList.sort(Integer::compareTo);
        return lineNumberList;
    }

    private void doAnalysis() {
        Body body = sootMethod.retrieveActiveBody();
        List<Unit> targetUnitList = super.findTargetedLineNumberUnit(body, super.startLineNumberList);
        Set<FlowAbstraction> initialTaintedFlowAbstraction = super.getInitialTaintedFlowAbstraction(targetUnitList);
        for (Unit unit : targetUnitList) {
            Set<Unit> visitedUnitSet = new HashSet<>();
            super.flowAbstractionSet = new HashSet<>(initialTaintedFlowAbstraction);
            intraTaintAnalysis(null, sootMethod, unit, 0, visitedUnitSet);
            allFlowAbstractionSet.addAll(flowAbstractionSet);
        }
    }

    private void intraTaintAnalysis(List<Value> sourceInputParams, SootMethod sootMethod, Unit currentUnit, int depth, Set<Unit> visitedUnitSet) {
        if (depth > MAX_ANALYSIS_DEPTH) return;

        Queue<Unit> queue = new LinkedList<>();
        queue.add(currentUnit);
        UnitGraph graph = new ExceptionalUnitGraph(sootMethod.retrieveActiveBody());

        while (!queue.isEmpty()) {
            Unit node = queue.poll();
            visitedUnitSet.add(node);
            analysisUnit(sourceInputParams, sootMethod, node, depth);

            List<Unit> predUnits = graph.getSuccsOf(node);
            for (Unit unit : predUnits) {
                if (!visitedUnitSet.contains(unit)) {
                    queue.add(unit);
                }
            }
        }
    }

    protected void analysisUnit(List<Value> sourceInputParams, SootMethod sootMethod, Unit unit, int depth) {
        if (depth > MAX_ANALYSIS_DEPTH) return;

        if (unit instanceof JInvokeStmt invokeStmt) {
            // if the unit is invocation statement
            InvokeExpr invokeExpr = invokeStmt.getInvokeExpr();

            if (invokeExpr instanceof JSpecialInvokeExpr specialInvokeExpr) {
                // resolve the constructor method
                Value base = specialInvokeExpr.getBase();
                if (checkIsTaint(base)) {
                    List<Value> args = specialInvokeExpr.getArgs();
                    for (Value arg : args) {
                        if (arg instanceof Local local) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                }
            } else if (invokeExpr instanceof JVirtualInvokeExpr virtualInvokeExpr) {
                Value base = virtualInvokeExpr.getBase();
                if (checkIsTaint(base)) {
                    List<Value> args = virtualInvokeExpr.getArgs();
                    for (Value arg : args) {
                        if (arg instanceof Local local) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                }
            } else if (invokeExpr instanceof JInterfaceInvokeExpr interfaceInvokeExpr) {
                Value base = interfaceInvokeExpr.getBase();
                if (checkIsTaint(base)) {
                    List<Value> args = interfaceInvokeExpr.getArgs();
                    for (Value arg : args) {
                        if (arg instanceof Local local) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                }
            }
        } else if (unit instanceof JAssignStmt assignStmt) {
            // if unit is assignment statement
            Value leftOp = assignStmt.getLeftOp();
            Value rightOp = assignStmt.getRightOp();

            if (checkIsTaint(rightOp)) { // taint flow analysis part
                if (leftOp instanceof Local local) {
                    FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                    flowAbstractionSet.add(flowAbstraction);
                } else if (leftOp instanceof JArrayRef arrayRef) {
                    Value base = arrayRef.getBase();
                    Value index = arrayRef.getIndex();
                    if (base instanceof Local) {
                        FlowAbstraction flowAbstraction = new FlowAbstraction(unit, (Local) base);
                        flowAbstractionSet.add(flowAbstraction);
                    }
                    if (index instanceof Local) {
                        FlowAbstraction flowAbstraction = new FlowAbstraction(unit, (Local) index);
                        flowAbstractionSet.add(flowAbstraction);
                    }
                } else if (leftOp instanceof JInstanceFieldRef instanceFieldRef) {
                    // access field
                    Local local = (Local) instanceFieldRef.getBase();
                    SootField field = instanceFieldRef.getField();
                    FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local, field);
                    flowAbstractionSet.add(flowAbstraction);
                    taintedSootFieldSet.add(field);
                } else if (leftOp instanceof JCastExpr castExpr) {
                    Value op = castExpr.getOp();
                    if (op instanceof Local local) {
                        FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                        flowAbstractionSet.add(flowAbstraction);
                    }
                } else if (leftOp instanceof JVirtualInvokeExpr virtualInvokeExpr) {
                    SootMethod invokeMethod = virtualInvokeExpr.getMethod();

                    if (invokeMethod.getDeclaringClass().getName().equals(scopedClassName)) {
                        // If it is a method call from a source class
                        List<Value> args = virtualInvokeExpr.getArgs();
                        depthFirstTaintAnalysis(args, invokeMethod, depth + 1);
                    } else {
                        List<Value> args = virtualInvokeExpr.getArgs();
                        for (Value arg : args) {
                            if (arg instanceof Local local) {
                                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                                flowAbstractionSet.add(flowAbstraction);
                            }
                        }

                        // resolve .toString(), .toJSONString(), .getString("xxx")
                        Value base = virtualInvokeExpr.getBase();
                        if (base instanceof Local local) {
                            FlowAbstraction flowAbstraction;
                            flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                } else if (leftOp instanceof JSpecialInvokeExpr specialInvokeExpr) {
                    SootMethod invokeMethod = specialInvokeExpr.getMethod();

                    if (invokeMethod.getDeclaringClass().getName().equals(scopedClassName)) {
                        List<Value> args = specialInvokeExpr.getArgs();
                        depthFirstTaintAnalysis(args, invokeMethod, depth + 1);
                    } else {
                        List<Value> args = specialInvokeExpr.getArgs();
                        for (Value arg : args) {
                            if (arg instanceof Local local) {
                                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                                flowAbstractionSet.add(flowAbstraction);
                            }
                        }
                    }
                } else if (leftOp instanceof JStaticInvokeExpr staticInvokeExpr) {
                    SootMethod invokedMethod = staticInvokeExpr.getMethod();

                    if (invokedMethod.getDeclaringClass().getName().equals(scopedClassName)) {
                        List<Value> args = staticInvokeExpr.getArgs();
                        depthFirstTaintAnalysis(args, invokedMethod, depth + 1);
                    } else {
                        List<Value> args = staticInvokeExpr.getArgs();
                        for (Value arg : args) {
                            if (arg instanceof Local local) {
                                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                                flowAbstractionSet.add(flowAbstraction);
                            }
                        }
                    }
                } else if (leftOp instanceof JInterfaceInvokeExpr interfaceInvokeExpr) {
                    Value base = interfaceInvokeExpr.getBase();
                    if (base instanceof Local local) {
                        if (!"this".equals(local.getName())) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                } else if (leftOp instanceof BinopExpr binopExpr) {
                    Value op1 = binopExpr.getOp1();
                    Value op2 = binopExpr.getOp2();
                    if (op1 instanceof Local local) {
                        FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                        flowAbstractionSet.add(flowAbstraction);
                    }
                    if (op2 instanceof Local local) {
                        FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                        flowAbstractionSet.add(flowAbstraction);
                    }
                }
            }
        } else if (unit instanceof JReturnStmt returnStmt) {
            if (depth == 0) return;
            Value op = returnStmt.getOp();
            // default taint
            if (op instanceof Local local) {
                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                flowAbstractionSet.add(flowAbstraction);
            } else {
                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, op);
                flowAbstractionSet.add(flowAbstraction);
            }
        } else if (unit instanceof JIdentityStmt identityStmt) {
            Value rightValue = identityStmt.getRightOp();
            if (checkIsTaint(rightValue)) {
                if(rightValue instanceof Local rightLocal) {
                    Body body = sootMethod.retrieveActiveBody();
                    List<Local> parameterLocals = body.getParameterLocals();
                    int i = parameterLocals.indexOf(rightLocal);
                    if (i != -1 && sootMethod.getDeclaringClass().getName().equals(scopedClassName)
                            && i < sourceInputParams.size()) {
                        // add a flow abstract
                        Value value = sourceInputParams.get(i);
                        if (value instanceof Local) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, (Local) value, null);
                            flowAbstractionSet.add(flowAbstraction);
                        }

                    }
                }
            }
        }
    }

    // inter-procedure taint analysis
    private void depthFirstTaintAnalysis(List<Value> sourceInputParams, SootMethod sootMethod, int depth) {
        if (depth > MAX_ANALYSIS_DEPTH) return;
        String name = sootMethod.getDeclaringClass().getName();

        if (!Objects.equals(name, scopedClassName)) return;

        UnitGraph cfg = new ExceptionalUnitGraph(sootMethod.retrieveActiveBody());
        List<Unit> tails = cfg.getHeads();
        Set<Unit> visitedUnitSet = new HashSet<>();
        for (Unit unit : tails) {
            intraTaintAnalysis(sourceInputParams, sootMethod, unit, depth, visitedUnitSet);
        }
    }
}
