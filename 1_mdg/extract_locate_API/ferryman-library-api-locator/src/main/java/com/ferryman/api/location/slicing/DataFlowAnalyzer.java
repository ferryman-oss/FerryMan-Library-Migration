package com.ferryman.api.location.slicing;

import soot.*;
import soot.jimple.InvokeExpr;
import soot.jimple.internal.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

abstract public class DataFlowAnalyzer {
    protected static final Integer MAX_ANALYSIS_DEPTH = 1;
    protected final SootMethod sootMethod;
    protected final String scopedClassName;
    protected final List<Integer> startLineNumberList;
    protected Set<FlowAbstraction> flowAbstractionSet; // flow abstraction set for one unit taint analysis
    protected Set<SootField> taintedSootFieldSet; // set of tainted soot field

    public DataFlowAnalyzer(SootMethod sootMethod, List<Integer> startLineNumberList) {
        this.sootMethod = sootMethod;
        this.startLineNumberList = startLineNumberList;
        this.scopedClassName = sootMethod.getDeclaringClass().getName();
        this.taintedSootFieldSet = new HashSet<>();
    }

    protected List<Unit> findTargetedLineNumberUnit(Body body, List<Integer> targetedLineNumber) {
        List<Unit> targetedUnitList = new ArrayList<>();
        for (Unit unit : body.getUnits()) {
            if (targetedLineNumber.contains(unit.getJavaSourceStartLineNumber())) {
                targetedUnitList.add(unit);
            }
        }
        return targetedUnitList;
    }

    // check whether value is tainted
    protected boolean checkIsTaint(Value value) {
        if (value == null) return false;
        if (value instanceof Local local) {
            for (FlowAbstraction flowAbstraction : flowAbstractionSet) {
                if (local.equals(flowAbstraction.getLocal())) {
                    return true;
                }
            }
        } else if (value instanceof JInstanceFieldRef instanceFieldRef) {
            SootField field = instanceFieldRef.getField();
            assert field != null;
            Local local = (Local) instanceFieldRef.getBase();
            for (FlowAbstraction flowAbstraction : flowAbstractionSet) {
                if (local.equals(flowAbstraction.getLocal())
                        && flowAbstraction.getField() != null
                        && field.getSignature().equals(flowAbstraction.getField().getSignature())) {
                    return true;
                }
            }
        } else if (value instanceof JArrayRef arrayRef) {
            Local local = (Local) arrayRef.getBase();
            for (FlowAbstraction flowAbstraction : flowAbstractionSet) {
                if (local.equals(flowAbstraction.getLocal())) {
                    return true;
                }
            }
        }
        return false;
    }

    // init the tainted flow abstraction
    protected Set<FlowAbstraction> getInitialTaintedFlowAbstraction(List<Unit> unitList) {
        Set<FlowAbstraction> flowAbstractionSet = new HashSet<>();
        for (Unit unit : unitList) {
            if (unit instanceof JAssignStmt assignStmt) {
                // if is assign statement
                Value leftOp = assignStmt.getLeftOp();
                Value rightOp = assignStmt.getRightOp();
                processOperationIsTaint(flowAbstractionSet, unit, leftOp);
                processOperationIsTaint(flowAbstractionSet, unit, rightOp);
            } else if (unit instanceof JInvokeStmt invokeStmt) {
                // if is invoke statement
                InvokeExpr invokeExpr = invokeStmt.getInvokeExpr();
                if (invokeExpr instanceof JSpecialInvokeExpr specialInvokeExpr) {
                    Value base = specialInvokeExpr.getBase();
                    if (base instanceof Local local) {
                        if (!"this".equals(local.getName())) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    } else if (base instanceof JInstanceFieldRef instanceFieldRef) {
                        // access field
                        SootField field = instanceFieldRef.getField();
                        FlowAbstraction flowAbstraction = new FlowAbstraction(unit, field);
                        flowAbstractionSet.add(flowAbstraction);
                        taintedSootFieldSet.add(field);
                    }
                    List<Value> args = specialInvokeExpr.getArgs();
                    for (Value arg : args) {
                        if (arg instanceof Local local) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                } else if (invokeExpr instanceof JStaticInvokeExpr staticInvokeExpr) {
                    List<Value> args = staticInvokeExpr.getArgs();
                    for (Value arg : args) {
                        if (arg instanceof Local local) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                } else if (invokeExpr instanceof JInterfaceInvokeExpr interfaceInvokeExpr) {
                    Value base = interfaceInvokeExpr.getBase();
                    if (base instanceof Local local) {
                        if (!"this".equals(local.getName())) {
                            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                            flowAbstractionSet.add(flowAbstraction);
                        }
                    }
                } else if (invokeExpr instanceof JInstanceFieldRef instanceFieldRef) {
                    // access field
                    SootField field = instanceFieldRef.getField();
                    FlowAbstraction flowAbstraction = new FlowAbstraction(unit, field);
                    flowAbstractionSet.add(flowAbstraction);
                    taintedSootFieldSet.add(field);
                }
            }
        }
        return flowAbstractionSet;
    }

    protected void processOperationIsTaint(Set<FlowAbstraction> flowAbstractionSet, Unit unit, Value operation) {
        if (operation instanceof JStaticInvokeExpr staticInvokeExpr) {
            List<Value> args = staticInvokeExpr.getArgs();
            for (Value arg : args) {
                if (arg instanceof Local local) {
                    FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                    flowAbstractionSet.add(flowAbstraction);
                }
            }
        } else if (operation instanceof JVirtualInvokeExpr virtualInvokeExpr) {
            Value base = virtualInvokeExpr.getBase();
            if (base instanceof Local local) {
                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                flowAbstractionSet.add(flowAbstraction);
            }
            List<Value> args = virtualInvokeExpr.getArgs();
            for (Value arg : args) {
                if (arg instanceof Local local) {
                    FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                    flowAbstractionSet.add(flowAbstraction);
                }
            }
        } else if (operation instanceof JSpecialInvokeExpr specialInvokeExpr) {
            Value base = specialInvokeExpr.getBase();
            if (base instanceof Local local) {
                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                flowAbstractionSet.add(flowAbstraction);
            } else if (base instanceof JInstanceFieldRef instanceFieldRef) {
                SootField field = instanceFieldRef.getField();
                FlowAbstraction flowAbstraction = new FlowAbstraction(unit, field);
                flowAbstractionSet.add(flowAbstraction);
                taintedSootFieldSet.add(field);
            }
        } else if (operation instanceof JInstanceFieldRef instanceFieldRef) {
            SootField field = instanceFieldRef.getField();
            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, field);
            flowAbstractionSet.add(flowAbstraction);
            taintedSootFieldSet.add(field);
        } else if (operation instanceof JInterfaceInvokeExpr interfaceInvokeExpr) {
            Value base = interfaceInvokeExpr.getBase();
            if (base instanceof Local local) {
                if (!"this".equals(local.getName())) {
                    FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
                    flowAbstractionSet.add(flowAbstraction);
                    for (Value arg : interfaceInvokeExpr.getArgs()) {
                        if (arg instanceof Local local2) {
                            FlowAbstraction flowAbstraction2 = new FlowAbstraction(unit, local2);
                            flowAbstractionSet.add(flowAbstraction2);
                        }
                    }
                }
            }
        } else if (operation instanceof Local local) {
            FlowAbstraction flowAbstraction = new FlowAbstraction(unit, local);
            flowAbstractionSet.add(flowAbstraction);
        }
    }
}
