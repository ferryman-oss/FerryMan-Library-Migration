package se.libmig;

import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;


public class ParseFileDiff {
    
    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: java ParseFileDiff <target_file_path>");
            System.exit(1);
        }
        
        String targetFilePath = args[0];
        
        try {
            // Validate input paths
            Path afterFile = Paths.get(targetFilePath);
            Path beforeFile = Paths.get(targetFilePath + ".bak");
            
            if (!Files.exists(afterFile)) {
                throw new IllegalArgumentException("Target file does not exist: " + afterFile);
            }
            if (!Files.exists(beforeFile)) {
                throw new IllegalArgumentException("Backup file does not exist: " + beforeFile);
            }
            

            String absolutePath = afterFile.toAbsolutePath().toString();
            int migWorkspaceIndex = absolutePath.indexOf("/mig_workspace/");
            
            if (migWorkspaceIndex == -1) {
                throw new IllegalArgumentException("Cannot find 'mig_workspace' in the file path: " + absolutePath);
            }
            
            String afterMigWorkspace = absolutePath.substring(migWorkspaceIndex + "/mig_workspace/".length());
            int nextSlashIndex = afterMigWorkspace.indexOf('/');
            
            if (nextSlashIndex == -1) {
                throw new IllegalArgumentException("Invalid path structure after 'mig_workspace': " + absolutePath);
            }
            
            String projectFolder = afterMigWorkspace.substring(0, nextSlashIndex);
            String projectRootPath = absolutePath.substring(0, migWorkspaceIndex) + "/mig_workspace/" + projectFolder;
            
            Path projectRoot = Paths.get(projectRootPath);
            if (!Files.isDirectory(projectRoot)) {
                throw new IllegalArgumentException("Project root path is not a directory: " + projectRoot);
            }
            
            // Read classpath files from __cache directory
            Path cacheDir = projectRoot.resolve("__cache");
            Path beforeClasspath = cacheDir.resolve("classpath_before.txt");
            Path afterClasspath = cacheDir.resolve("classpath_after.txt");
            
            String[] beforeCp = readClasspath(beforeClasspath);
            String[] afterCp = readClasspath(afterClasspath);
            
            // Parse both versions
            String beforeSource = Files.readString(beforeFile);
            String afterSource = Files.readString(afterFile);
            
            CompilationUnit beforeAST = parseJavaFile(beforeSource, beforeCp, targetFilePath);
            CompilationUnit afterAST = parseJavaFile(afterSource, afterCp, targetFilePath);
            
            // Extract API information
            ApiInfo beforeApi = extractApiInfo(beforeAST);
            ApiInfo afterApi = extractApiInfo(afterAST);
            
            // Compare and generate report
            ApiDiff diff = compareApis(beforeApi, afterApi);
            String report = generateMarkdownReport(diff, targetFilePath);
            
            System.out.println(report);
            
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
    
    /**
     * Read classpath from file and filter out non-jar files
     */
    private static String[] readClasspath(Path classpathFile) throws IOException {
        if (!Files.exists(classpathFile)) {
            System.err.println("Warning: Classpath file does not exist: " + classpathFile);
            return new String[0];
        }
        
        String content = Files.readString(classpathFile).trim();
        if (content.isEmpty()) {
            return new String[0];
        }
        
        // Split by path separator (: on Linux, ; on Windows)
        String separator = content.contains(";") ? ";" : ":";
        String[] allPaths = content.split(separator);
        
        // Filter to keep only jar files and directories
        // Skip native libraries (.so, .dll, .dylib) and other non-jar files
        List<String> validPaths = new ArrayList<>();
        for (String path : allPaths) {
            path = path.trim();
            if (path.isEmpty()) {
                continue;
            }
            
            Path p = Paths.get(path);
            // Keep directories and jar files only
            if (Files.isDirectory(p) || path.toLowerCase().endsWith(".jar")) {
                validPaths.add(path);
            }
            // Skip .so, .dll, .dylib, and other non-jar files
        }
        
        return validPaths.toArray(new String[0]);
    }
    
    /**
     * Parse Java source file using JDT
     */
    private static CompilationUnit parseJavaFile(String source, String[] classpath, String unitName) {
        ASTParser parser = ASTParser.newParser(AST.JLS21);
        parser.setSource(source.toCharArray());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setResolveBindings(true);
        parser.setBindingsRecovery(true);
        parser.setStatementsRecovery(true);
        parser.setUnitName(unitName);
        
        Map<String, String> options = JavaCore.getOptions();
        options.put(JavaCore.COMPILER_COMPLIANCE, JavaCore.VERSION_17);
        options.put(JavaCore.COMPILER_CODEGEN_TARGET_PLATFORM, JavaCore.VERSION_17);
        options.put(JavaCore.COMPILER_SOURCE, JavaCore.VERSION_17);
        parser.setCompilerOptions(options);
        
        // Set environment for resolving types
        if (classpath != null && classpath.length > 0) {
            parser.setEnvironment(classpath, null, null, true);
        }
        
        return (CompilationUnit) parser.createAST(null);
    }
    
    /**
     * Extract public/protected API information from AST
     */
    private static ApiInfo extractApiInfo(CompilationUnit cu) {
        ApiInfo apiInfo = new ApiInfo();
        
        // Extract package name
        PackageDeclaration packageDecl = cu.getPackage();
        if (packageDecl != null) {
            apiInfo.packageName = packageDecl.getName().getFullyQualifiedName();
        }
        
        cu.accept(new ASTVisitor() {
            // Stack to track nested class hierarchy
            private Deque<String> classNameStack = new ArrayDeque<>();
            
            @Override
            public boolean visit(TypeDeclaration node) {
                int modifiers = node.getModifiers();
                if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
                    
                    ClassInfo classInfo = new ClassInfo();
                    classInfo.packageName = apiInfo.packageName;
                    classInfo.name = node.getName().getIdentifier();
                    classInfo.isInterface = node.isInterface();
                    classInfo.modifiers = java.lang.reflect.Modifier.toString(modifiers);
                    
                    // Set enclosing class if this is a nested class
                    if (!classNameStack.isEmpty()) {
                        classInfo.enclosingClass = String.join(".", classNameStack);
                    }
                    
                    // Push current class to stack for nested classes
                    classNameStack.push(classInfo.name);
                    
                    // Super class
                    Type superclassType = node.getSuperclassType();
                    if (superclassType != null) {
                        classInfo.superClass = superclassType.toString();
                    }
                    
                    // Interfaces
                    List<?> interfaces = node.superInterfaceTypes();
                    for (Object obj : interfaces) {
                        Type interfaceType = (Type) obj;
                        classInfo.interfaces.add(interfaceType.toString());
                    }
                    
                    // Type parameters
                    List<?> typeParams = node.typeParameters();
                    for (Object obj : typeParams) {
                        TypeParameter tp = (TypeParameter) obj;
                        classInfo.typeParameters.add(tp.toString());
                    }
                    
                    apiInfo.classes.add(classInfo);
                    
                    // Continue visiting children to handle nested classes and members
                    // We'll pop from stack in endVisit
                    return true;
                }
                return true;
            }
            
            @Override
            public void endVisit(TypeDeclaration node) {
                int modifiers = node.getModifiers();
                if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
                    // Pop from stack when leaving this class
                    if (!classNameStack.isEmpty()) {
                        classNameStack.pop();
                    }
                }
            }
            
            @Override
            public boolean visit(EnumDeclaration node) {
                int modifiers = node.getModifiers();
                if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
                    ClassInfo classInfo = new ClassInfo();
                    classInfo.packageName = apiInfo.packageName;
                    classInfo.name = node.getName().getIdentifier();
                    classInfo.isEnum = true;
                    classInfo.modifiers = java.lang.reflect.Modifier.toString(modifiers);
                    
                    // Set enclosing class if this is a nested enum
                    if (!classNameStack.isEmpty()) {
                        classInfo.enclosingClass = String.join(".", classNameStack);
                    }
                    
                    classNameStack.push(classInfo.name);
                    
                    // Interfaces
                    List<?> interfaces = node.superInterfaceTypes();
                    for (Object obj : interfaces) {
                        Type interfaceType = (Type) obj;
                        classInfo.interfaces.add(interfaceType.toString());
                    }
                    
                    apiInfo.classes.add(classInfo);
                    return true;
                }
                return true;
            }
            
            @Override
            public void endVisit(EnumDeclaration node) {
                int modifiers = node.getModifiers();
                if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
                    if (!classNameStack.isEmpty()) {
                        classNameStack.pop();
                    }
                }
            }
            
            @Override
            public boolean visit(MethodDeclaration node) {
                int modifiers = node.getModifiers();
                if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
                    MethodInfo methodInfo = new MethodInfo();
                    methodInfo.packageName = apiInfo.packageName;
                    methodInfo.name = node.getName().getIdentifier();
                    methodInfo.modifiers = java.lang.reflect.Modifier.toString(modifiers);
                    methodInfo.isConstructor = node.isConstructor();
                    
                    // Set class name (with nesting if applicable)
                    if (!classNameStack.isEmpty()) {
                        // Reverse the stack to get correct order (outer to inner)
                        List<String> classPath = new ArrayList<>(classNameStack);
                        Collections.reverse(classPath);
                        methodInfo.className = String.join(".", classPath);
                    }
                    
                    // Return type
                    Type returnType = node.getReturnType2();
                    if (returnType != null) {
                        methodInfo.returnType = returnType.toString();
                    } else {
                        methodInfo.returnType = "void";
                    }
                    
                    // Parameters
                    List<?> parameters = node.parameters();
                    for (Object obj : parameters) {
                        SingleVariableDeclaration param = (SingleVariableDeclaration) obj;
                        String paramStr = param.getType().toString() + " " + param.getName().getIdentifier();
                        if (param.isVarargs()) {
                            paramStr = param.getType().toString() + "... " + param.getName().getIdentifier();
                        }
                        methodInfo.parameters.add(paramStr);
                    }
                    
                    // Exceptions
                    List<?> exceptions = node.thrownExceptionTypes();
                    for (Object obj : exceptions) {
                        Type exceptionType = (Type) obj;
                        methodInfo.exceptions.add(exceptionType.toString());
                    }
                    
                    // Type parameters
                    List<?> typeParams = node.typeParameters();
                    for (Object obj : typeParams) {
                        TypeParameter tp = (TypeParameter) obj;
                        methodInfo.typeParameters.add(tp.toString());
                    }
                    
                    apiInfo.methods.add(methodInfo);
                }
                return true;
            }
            
            @Override
            public boolean visit(FieldDeclaration node) {
                int modifiers = node.getModifiers();
                if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
                    Type type = node.getType();
                    List<?> fragments = node.fragments();
                    
                    for (Object obj : fragments) {
                        VariableDeclarationFragment fragment = (VariableDeclarationFragment) obj;
                        FieldInfo fieldInfo = new FieldInfo();
                        fieldInfo.packageName = apiInfo.packageName;
                        fieldInfo.name = fragment.getName().getIdentifier();
                        fieldInfo.type = type.toString();
                        fieldInfo.modifiers = java.lang.reflect.Modifier.toString(modifiers);
                        
                        // Set class name (with nesting if applicable)
                        if (!classNameStack.isEmpty()) {
                            List<String> classPath = new ArrayList<>(classNameStack);
                            Collections.reverse(classPath);
                            fieldInfo.className = String.join(".", classPath);
                        }
                        
                        apiInfo.fields.add(fieldInfo);
                    }
                }
                return true;
            }
        });
        
        return apiInfo;
    }
    
    /**
     * Compare two API versions and generate diff
     */
    private static ApiDiff compareApis(ApiInfo before, ApiInfo after) {
        ApiDiff diff = new ApiDiff();
        
        // Compare classes
        Map<String, ClassInfo> beforeClasses = before.classes.stream()
            .collect(Collectors.toMap(c -> c.name, c -> c));
        Map<String, ClassInfo> afterClasses = after.classes.stream()
            .collect(Collectors.toMap(c -> c.name, c -> c));
        
        // Added classes
        for (String name : afterClasses.keySet()) {
            if (!beforeClasses.containsKey(name)) {
                diff.addedClasses.add(afterClasses.get(name));
            }
        }
        
        // Removed classes
        for (String name : beforeClasses.keySet()) {
            if (!afterClasses.containsKey(name)) {
                diff.removedClasses.add(beforeClasses.get(name));
            }
        }
        
        // Modified classes
        for (String name : beforeClasses.keySet()) {
            if (afterClasses.containsKey(name)) {
                ClassInfo beforeClass = beforeClasses.get(name);
                ClassInfo afterClass = afterClasses.get(name);
                
                if (!beforeClass.equals(afterClass)) {
                    diff.modifiedClasses.add(new Pair<>(beforeClass, afterClass));
                }
            }
        }
        
        // Compare methods using base signature (name + parameters)
        Map<String, MethodInfo> beforeMethodsBase = before.methods.stream()
            .collect(Collectors.toMap(m -> m.getBaseSignature(), m -> m, (m1, m2) -> m1));
        Map<String, MethodInfo> afterMethodsBase = after.methods.stream()
            .collect(Collectors.toMap(m -> m.getBaseSignature(), m -> m, (m1, m2) -> m1));
        
        // Check for modified methods (same base signature, different full signature)
        for (String baseSig : beforeMethodsBase.keySet()) {
            if (afterMethodsBase.containsKey(baseSig)) {
                MethodInfo beforeMethod = beforeMethodsBase.get(baseSig);
                MethodInfo afterMethod = afterMethodsBase.get(baseSig);
                if (!beforeMethod.getSignature().equals(afterMethod.getSignature())) {
                    diff.modifiedMethods.add(new Pair<>(beforeMethod, afterMethod));
                }
            }
        }
        
        // Removed methods (exist in before but not in after)
        for (String baseSig : beforeMethodsBase.keySet()) {
            if (!afterMethodsBase.containsKey(baseSig)) {
                diff.removedMethods.add(beforeMethodsBase.get(baseSig));
            }
        }
        
        // Added methods (exist in after but not in before)
        for (String baseSig : afterMethodsBase.keySet()) {
            if (!beforeMethodsBase.containsKey(baseSig)) {
                diff.addedMethods.add(afterMethodsBase.get(baseSig));
            }
        }
        
        // Compare fields
        Map<String, FieldInfo> beforeFields = before.fields.stream()
            .collect(Collectors.toMap(f -> f.name, f -> f));
        Map<String, FieldInfo> afterFields = after.fields.stream()
            .collect(Collectors.toMap(f -> f.name, f -> f));
        
        // Added fields
        for (String name : afterFields.keySet()) {
            if (!beforeFields.containsKey(name)) {
                diff.addedFields.add(afterFields.get(name));
            }
        }
        
        // Removed fields
        for (String name : beforeFields.keySet()) {
            if (!afterFields.containsKey(name)) {
                diff.removedFields.add(beforeFields.get(name));
            }
        }
        
        // Modified fields
        for (String name : beforeFields.keySet()) {
            if (afterFields.containsKey(name)) {
                FieldInfo beforeField = beforeFields.get(name);
                FieldInfo afterField = afterFields.get(name);
                
                if (!beforeField.equals(afterField)) {
                    diff.modifiedFields.add(new Pair<>(beforeField, afterField));
                }
            }
        }
        
        return diff;
    }
    
    /**
     * Analyze changes between before and after for a class
     */
    private static String analyzeClassChanges(ClassInfo before, ClassInfo after) {
        List<String> changes = new ArrayList<>();
        
        if (!before.modifiers.equals(after.modifiers)) {
            changes.add("modifiers changed (" + before.modifiers + " -> " + after.modifiers + ")");
        }
        
        if (before.isInterface != after.isInterface) {
            changes.add("type changed (" + (before.isInterface ? "interface" : "class") + " -> " + (after.isInterface ? "interface" : "class") + ")");
        }
        
        if (!Objects.equals(before.superClass, after.superClass)) {
            String beforeSuper = before.superClass != null ? before.superClass : "none";
            String afterSuper = after.superClass != null ? after.superClass : "none";
            changes.add("superclass changed (" + beforeSuper + " -> " + afterSuper + ")");
        }
        
        Set<String> beforeInterfaces = new HashSet<>(before.interfaces);
        Set<String> afterInterfaces = new HashSet<>(after.interfaces);
        
        Set<String> addedInterfaces = new HashSet<>(afterInterfaces);
        addedInterfaces.removeAll(beforeInterfaces);
        if (!addedInterfaces.isEmpty()) {
            changes.add("added interfaces: " + String.join(", ", addedInterfaces));
        }
        
        Set<String> removedInterfaces = new HashSet<>(beforeInterfaces);
        removedInterfaces.removeAll(afterInterfaces);
        if (!removedInterfaces.isEmpty()) {
            changes.add("removed interfaces: " + String.join(", ", removedInterfaces));
        }
        
        return String.join(", ", changes);
    }
    
    /**
     * Analyze changes between before and after for a method
     */
    private static String analyzeMethodChanges(MethodInfo before, MethodInfo after) {
        List<String> changes = new ArrayList<>();
        
        if (!before.modifiers.equals(after.modifiers)) {
            changes.add("modifiers changed (" + before.modifiers + " -> " + after.modifiers + ")");
        }
        
        if (!before.returnType.equals(after.returnType)) {
            changes.add("return type changed (" + before.returnType + " -> " + after.returnType + ")");
        }
        
        if (!before.parameters.equals(after.parameters)) {
            changes.add("parameters changed");
        }
        
        Set<String> beforeExceptions = new HashSet<>(before.exceptions);
        Set<String> afterExceptions = new HashSet<>(after.exceptions);
        
        Set<String> addedExceptions = new HashSet<>(afterExceptions);
        addedExceptions.removeAll(beforeExceptions);
        if (!addedExceptions.isEmpty()) {
            changes.add("added throws " + String.join(", ", addedExceptions));
        }
        
        Set<String> removedExceptions = new HashSet<>(beforeExceptions);
        removedExceptions.removeAll(afterExceptions);
        if (!removedExceptions.isEmpty()) {
            changes.add("removed throws " + String.join(", ", removedExceptions));
        }
        
        return String.join(", ", changes);
    }
    
    /**
     * Analyze changes between before and after for a field
     */
    private static String analyzeFieldChanges(FieldInfo before, FieldInfo after) {
        List<String> changes = new ArrayList<>();
        
        if (!before.modifiers.equals(after.modifiers)) {
            changes.add("modifiers changed (" + before.modifiers + " -> " + after.modifiers + ")");
        }
        
        if (!before.type.equals(after.type)) {
            changes.add("type changed (" + before.type + " -> " + after.type + ")");
        }
        
        return String.join(", ", changes);
    }
    
    /**
     * Generate LLM-friendly format report
     */
    private static String generateMarkdownReport(ApiDiff diff, String targetFile) {
        if (diff.isEmpty()) {
            return "No Breaking Change Found";
        }

        StringBuilder sb = new StringBuilder();
        
        // CLASS CHANGES
        if (!diff.addedClasses.isEmpty() || !diff.removedClasses.isEmpty() || !diff.modifiedClasses.isEmpty()) {
            sb.append("# CLASS CHANGES\n\n");
            
            if (!diff.addedClasses.isEmpty()) {
                sb.append("## Added\n");
                for (ClassInfo cls : diff.addedClasses) {
                    String type = cls.isInterface ? "interface" : (cls.isEnum ? "enum" : "class");
                    sb.append("- ").append(cls.getFullyQualifiedName())
                      .append(" (").append(cls.modifiers).append(" ").append(type).append(")\n");
                }
                sb.append("\n");
            }
            
            if (!diff.removedClasses.isEmpty()) {
                sb.append("## Removed\n");
                for (ClassInfo cls : diff.removedClasses) {
                    String type = cls.isInterface ? "interface" : (cls.isEnum ? "enum" : "class");
                    sb.append("- ").append(cls.getFullyQualifiedName())
                      .append(" (").append(cls.modifiers).append(" ").append(type).append(")\n");
                }
                sb.append("\n");
            }
            
            if (!diff.modifiedClasses.isEmpty()) {
                sb.append("## Modified\n");
                for (Pair<ClassInfo, ClassInfo> pair : diff.modifiedClasses) {
                    sb.append("- ").append(pair.first.getFullyQualifiedName()).append("\n");
                    sb.append("  Before: ").append(pair.first.toSignature()).append("\n");
                    sb.append("  After: ").append(pair.second.toSignature()).append("\n");
                    String changes = analyzeClassChanges(pair.first, pair.second);
                    if (!changes.isEmpty()) {
                        sb.append("  Changes: ").append(changes).append("\n");
                    }
                }
                sb.append("\n");
            }
        }
        
        // METHOD CHANGES
        if (!diff.addedMethods.isEmpty() || !diff.removedMethods.isEmpty() || !diff.modifiedMethods.isEmpty()) {
            sb.append("# METHOD CHANGES\n\n");
            
            if (!diff.addedMethods.isEmpty()) {
                sb.append("## Added\n");
                for (MethodInfo method : diff.addedMethods) {
                    sb.append("- ").append(method.getFullyQualifiedSignature())
                      .append(" (").append(method.modifiers).append(")\n");
                }
                sb.append("\n");
            }
            
            if (!diff.removedMethods.isEmpty()) {
                sb.append("## Removed\n");
                for (MethodInfo method : diff.removedMethods) {
                    sb.append("- ").append(method.getFullyQualifiedSignature())
                      .append(" (").append(method.modifiers).append(")\n");
                }
                sb.append("\n");
            }
            
            if (!diff.modifiedMethods.isEmpty()) {
                sb.append("## Modified\n");
                for (Pair<MethodInfo, MethodInfo> pair : diff.modifiedMethods) {
                    sb.append("- ").append(pair.first.getFullyQualifiedName())
                      .append("(").append(String.join(", ", pair.first.parameters)).append(")\n");
                    sb.append("  Before: ").append(pair.first.getSignature()).append("\n");
                    sb.append("  After: ").append(pair.second.getSignature()).append("\n");
                    String changes = analyzeMethodChanges(pair.first, pair.second);
                    if (!changes.isEmpty()) {
                        sb.append("  Changes: ").append(changes).append("\n");
                    }
                }
                sb.append("\n");
            }
        }
        
        // FIELD CHANGES
        if (!diff.addedFields.isEmpty() || !diff.removedFields.isEmpty() || !diff.modifiedFields.isEmpty()) {
            sb.append("# FIELD CHANGES\n\n");
            
            if (!diff.addedFields.isEmpty()) {
                sb.append("## Added\n");
                for (FieldInfo field : diff.addedFields) {
                    sb.append("- ").append(field.getFullyQualifiedName())
                      .append(": ").append(field.type)
                      .append(" (").append(field.modifiers).append(")\n");
                }
                sb.append("\n");
            }
            
            if (!diff.removedFields.isEmpty()) {
                sb.append("## Removed\n");
                for (FieldInfo field : diff.removedFields) {
                    sb.append("- ").append(field.getFullyQualifiedName())
                      .append(": ").append(field.type)
                      .append(" (").append(field.modifiers).append(")\n");
                }
                sb.append("\n");
            }
            
            if (!diff.modifiedFields.isEmpty()) {
                sb.append("## Modified\n");
                for (Pair<FieldInfo, FieldInfo> pair : diff.modifiedFields) {
                    sb.append("- ").append(pair.first.getFullyQualifiedName()).append("\n");
                    sb.append("  Before: ").append(pair.first.toSignature()).append("\n");
                    sb.append("  After: ").append(pair.second.toSignature()).append("\n");
                    String changes = analyzeFieldChanges(pair.first, pair.second);
                    if (!changes.isEmpty()) {
                        sb.append("  Changes: ").append(changes).append("\n");
                    }
                }
                sb.append("\n");
            }
        }
        
        return sb.toString().trim();
    }
    
    // Helper classes
    
    static class ApiInfo {
        String packageName = "";
        List<ClassInfo> classes = new ArrayList<>();
        List<MethodInfo> methods = new ArrayList<>();
        List<FieldInfo> fields = new ArrayList<>();
    }
    
    static class ClassInfo {
        String packageName = "";
        String name;
        String modifiers;
        boolean isInterface = false;
        boolean isEnum = false;
        String superClass;
        String enclosingClass = null;  // For nested classes
        List<String> interfaces = new ArrayList<>();
        List<String> typeParameters = new ArrayList<>();
        
        String getFullyQualifiedName() {
            StringBuilder sb = new StringBuilder();
            if (!packageName.isEmpty()) {
                sb.append(packageName).append(".");
            }
            if (enclosingClass != null && !enclosingClass.isEmpty()) {
                sb.append(enclosingClass).append(".");
            }
            sb.append(name);
            return sb.toString();
        }
        
        String toSignature() {
            StringBuilder sb = new StringBuilder();
            sb.append(modifiers).append(" ");
            if (isInterface) {
                sb.append("interface ");
            } else if (isEnum) {
                sb.append("enum ");
            } else {
                sb.append("class ");
            }
            sb.append(name);
            
            if (!typeParameters.isEmpty()) {
                sb.append("<").append(String.join(", ", typeParameters)).append(">");
            }
            
            if (superClass != null && !superClass.isEmpty()) {
                sb.append(" extends ").append(superClass);
            }
            
            if (!interfaces.isEmpty()) {
                sb.append(" implements ").append(String.join(", ", interfaces));
            }
            
            return sb.toString();
        }
        
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ClassInfo that = (ClassInfo) o;
            return isInterface == that.isInterface &&
                   isEnum == that.isEnum &&
                   Objects.equals(name, that.name) &&
                   Objects.equals(modifiers, that.modifiers) &&
                   Objects.equals(superClass, that.superClass) &&
                   Objects.equals(interfaces, that.interfaces) &&
                   Objects.equals(typeParameters, that.typeParameters);
        }
        
        @Override
        public int hashCode() {
            return Objects.hash(name, modifiers, isInterface, isEnum, superClass, interfaces, typeParameters);
        }
    }
    
    static class MethodInfo {
        String packageName = "";
        String className = "";  // Fully qualified class name (with nesting)
        String name;
        String modifiers;
        String returnType;
        boolean isConstructor = false;
        List<String> parameters = new ArrayList<>();
        List<String> exceptions = new ArrayList<>();
        List<String> typeParameters = new ArrayList<>();
        
        String getFullyQualifiedName() {
            StringBuilder sb = new StringBuilder();
            if (!packageName.isEmpty()) {
                sb.append(packageName).append(".");
            }
            if (!className.isEmpty()) {
                sb.append(className).append(".");
            }
            sb.append(name);
            return sb.toString();
        }
        
        String getFullyQualifiedSignature() {
            StringBuilder sb = new StringBuilder();
            sb.append(getFullyQualifiedName());
            sb.append("(").append(String.join(", ", parameters)).append(")");
            if (!isConstructor && returnType != null && !returnType.isEmpty()) {
                sb.append(": ").append(returnType);
            }
            return sb.toString();
        }
        
        // Base signature: name + parameters (used for matching methods)
        String getBaseSignature() {
            return name + "(" + String.join(", ", parameters) + ")";
        }
        
        // Full signature: includes modifiers, return type, and exceptions
        String getSignature() {
            StringBuilder sb = new StringBuilder();
            sb.append(modifiers).append(" ");
            
            if (!typeParameters.isEmpty()) {
                sb.append("<").append(String.join(", ", typeParameters)).append("> ");
            }
            
            if (!isConstructor) {
                sb.append(returnType).append(" ");
            }
            
            sb.append(name);
            sb.append("(").append(String.join(", ", parameters)).append(")");
            
            if (!exceptions.isEmpty()) {
                sb.append(" throws ").append(String.join(", ", exceptions));
            }
            
            return sb.toString();
        }
        
        String toSignature() {
            return getSignature();
        }
        
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            MethodInfo that = (MethodInfo) o;
            return isConstructor == that.isConstructor &&
                   Objects.equals(name, that.name) &&
                   Objects.equals(modifiers, that.modifiers) &&
                   Objects.equals(returnType, that.returnType) &&
                   Objects.equals(parameters, that.parameters) &&
                   Objects.equals(exceptions, that.exceptions) &&
                   Objects.equals(typeParameters, that.typeParameters);
        }
        
        @Override
        public int hashCode() {
            return Objects.hash(name, modifiers, returnType, isConstructor, parameters, exceptions, typeParameters);
        }
    }
    
    static class FieldInfo {
        String packageName = "";
        String className = "";  // Fully qualified class name (with nesting)
        String name;
        String type;
        String modifiers;
        
        String getFullyQualifiedName() {
            StringBuilder sb = new StringBuilder();
            if (!packageName.isEmpty()) {
                sb.append(packageName).append(".");
            }
            if (!className.isEmpty()) {
                sb.append(className).append(".");
            }
            sb.append(name);
            return sb.toString();
        }
        
        String toSignature() {
            return modifiers + " " + type + " " + name;
        }
        
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            FieldInfo that = (FieldInfo) o;
            return Objects.equals(name, that.name) &&
                   Objects.equals(type, that.type) &&
                   Objects.equals(modifiers, that.modifiers);
        }
        
        @Override
        public int hashCode() {
            return Objects.hash(name, type, modifiers);
        }
    }
    
    static class ApiDiff {
        List<ClassInfo> addedClasses = new ArrayList<>();
        List<ClassInfo> removedClasses = new ArrayList<>();
        List<Pair<ClassInfo, ClassInfo>> modifiedClasses = new ArrayList<>();
        
        List<MethodInfo> addedMethods = new ArrayList<>();
        List<MethodInfo> removedMethods = new ArrayList<>();
        List<Pair<MethodInfo, MethodInfo>> modifiedMethods = new ArrayList<>();
        
        List<FieldInfo> addedFields = new ArrayList<>();
        List<FieldInfo> removedFields = new ArrayList<>();
        List<Pair<FieldInfo, FieldInfo>> modifiedFields = new ArrayList<>();
        
        boolean isEmpty() {
            return addedClasses.isEmpty() && removedClasses.isEmpty() && modifiedClasses.isEmpty() &&
                   addedMethods.isEmpty() && removedMethods.isEmpty() && modifiedMethods.isEmpty() &&
                   addedFields.isEmpty() && removedFields.isEmpty() && modifiedFields.isEmpty();
        }
    }
    
    static class Pair<F, S> {
        final F first;
        final S second;
        
        Pair(F first, S second) {
            this.first = first;
            this.second = second;
        }
    }
}
