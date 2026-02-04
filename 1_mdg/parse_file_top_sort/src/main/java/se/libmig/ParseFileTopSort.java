package se.libmig;

import org.eclipse.jdt.core.dom.*;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.compiler.IProblem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets; 
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Matcher;  
import java.util.regex.Pattern; 


public class ParseFileTopSort {

    private final Map<String, Set<String>> graph = new HashMap<>();
    
    private final Map<String, String> definitionMap = new HashMap<>();

    private final String projectRootPath;
    private final String[] sourcePaths;
    private final String[] classpathEntries;
    private final List<String> targetFiles;


    private final boolean verbose;


    public ParseFileTopSort(String projectRootPath, String[] sourcePaths, String[] classpathEntries, List<String> targetFiles, boolean verbose) {
        this.projectRootPath = projectRootPath; 
        this.sourcePaths = sourcePaths;
        this.classpathEntries = classpathEntries;
        this.targetFiles = targetFiles.stream().map(this::normalizePath).toList();
        this.verbose = verbose;
    }


    private String normalizePath(String path) {
        try {
            return new File(path).getCanonicalPath();
        } catch (IOException e) {
            System.err.println("Warning: Failed to normalize path: " + path);
            return path; 
        }
    }
    
    // Create an ASTParser configured with context
    private ASTParser createParser() {
        ASTParser parser = ASTParser.newParser(AST.JLS17); 
        parser.setResolveBindings(true); 
        parser.setKind(ASTParser.K_COMPILATION_UNIT); 
        parser.setBindingsRecovery(true); 

        String[] encodings = new String[sourcePaths.length];
        Arrays.fill(encodings, "UTF-8");

        parser.setEnvironment(classpathEntries, sourcePaths, encodings, true);
        
        Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions(JavaCore.VERSION_17, options);
        parser.setCompilerOptions(options);

        return parser;
    }

    // Pass 1: Build definition map
    private void buildDefinitionMap() {
        System.out.println("Phase 1: Building definition map...");
        for (String filePath : targetFiles) {
            String fileContent;
            try {
                fileContent = Files.readString(Paths.get(filePath));
            } catch (IOException e) {
                System.err.println("  Error: Cannot read file: " + filePath);
                continue;
            }

            // Use a new parser instance for each file (avoid state pollution)
            ASTParser parser = createParser();

            String unitName = makeUnitName(filePath);
            parser.setSource(fileContent.toCharArray());
            parser.setUnitName(unitName);

            CompilationUnit cu = (CompilationUnit) parser.createAST(null);

            // ---- Output detailed diagnostics only in verbose mode ----
            if (this.verbose) {
                System.out.println("  Parsing: " + Paths.get(projectRootPath).relativize(Paths.get(filePath)) + "  unitName=" + unitName);
                if (cu.getPackage() != null) {
                    System.out.println("    package: " + cu.getPackage().getName().getFullyQualifiedName());
                } else {
                    System.out.println("    package: <default>");
                }
                System.out.println("    top-level types count: " + cu.types().size());
                cu.types().forEach(t -> {
                    if (t instanceof TypeDeclaration) {
                        TypeDeclaration td = (TypeDeclaration) t;
                        System.out.println("      TypeDeclaration: " + td.getName().getIdentifier());
                        ITypeBinding binding = td.resolveBinding();
                        System.out.println("        binding: " + (binding == null ? "NULL" : binding.getQualifiedName()));
                    } else {
                        System.out.println("      Other type node: " + t.getClass().getSimpleName());
                    }
                });

                IProblem[] problems = cu.getProblems();
                if (problems != null && problems.length > 0) {
                    System.out.println("    compilation problems:");
                    for (IProblem p : problems) {
                        System.out.println("      " + (p.isError() ? "ERROR" : "WARN") + " @ " + p.getSourceLineNumber() + ": " + p.getMessage());
                    }
                }
            }
            // ---- end verbose ----

            cu.accept(new ASTVisitor() {
                // Helper method to add type definitions to the map
                private void addBindingToMap(ITypeBinding binding, String path) {
                    if (binding == null) return;
                    ITypeBinding rawType = binding.getErasure();
                    if (rawType == null) return;
                    String fqn = rawType.getQualifiedName();
                    if (fqn != null && !fqn.isEmpty()) {
                        definitionMap.put(fqn, normalizePath(path));
                    }
                }

                @Override
                public boolean visit(TypeDeclaration node) {
                    // Collect all types including inner classes
                    addBindingToMap(node.resolveBinding(), filePath);
                    return true;
                }

                @Override
                public boolean visit(EnumDeclaration node) {
                    // Collect all enums including inner enums
                    addBindingToMap(node.resolveBinding(), filePath);
                    return true;
                }

                @Override
                public boolean visit(RecordDeclaration node) {
                    // Collect all records
                    addBindingToMap(node.resolveBinding(), filePath);
                    return true;
                }

                @Override
                public boolean visit(AnnotationTypeDeclaration node) {
                    // Collect all annotation types
                    addBindingToMap(node.resolveBinding(), filePath);
                    return true;
                }
            });
        }

        System.out.println("Phase 1: Definition map built, found " + definitionMap.size() + " top-level types.");
        if (this.verbose) {
            definitionMap.forEach((k,v) -> {
                System.out.println("  " + k + " -> " + Paths.get(projectRootPath).relativize(Paths.get(v)));
            });
        }
    }

    // Pass 2: Find dependencies
    private void findDependencies() {
        System.out.println("Phase 2: Finding dependencies...");
        for (String fileA : targetFiles) {
            String fileContent;
            try {
                fileContent = Files.readString(Paths.get(fileA));
            } catch (IOException e) {
                System.err.println("  Error: Cannot read file: " + fileA);
                continue;
            }

            ASTParser parser = createParser();
            String unitName = makeUnitName(fileA);
            parser.setSource(fileContent.toCharArray());
            parser.setUnitName(unitName);

            CompilationUnit cu = (CompilationUnit) parser.createAST(null);

            // ---- Parse and collect imports & package (for fallback heuristics) ----
            String currentPackage = "<default>";
            if (cu.getPackage() != null) currentPackage = cu.getPackage().getName().getFullyQualifiedName();

            Set<String> importFQNs = new HashSet<>();           // Explicitly imported fully qualified class names
            Set<String> wildcardImports = new HashSet<>();      // Wildcard imported package names (com.foo.*)
            Set<String> staticWildcardImports = new HashSet<>(); // Static wildcard imports (com.foo.Bar.*)
            
            cu.imports().forEach(im -> {
                if (im instanceof ImportDeclaration) {
                    ImportDeclaration id = (ImportDeclaration) im;
                    String imp = id.getName().getFullyQualifiedName();
                    
                    if (id.isOnDemand()) {
                        // Wildcard import: import com.foo.* or import static com.foo.Bar.*
                        if (id.isStatic()) {
                            staticWildcardImports.add(imp);
                        } else {
                            wildcardImports.add(imp);
                        }
                    } else {
                        // Explicit import: import com.foo.Bar or import static com.foo.Bar.method
                    importFQNs.add(imp);
                        // For static imports, also record the declaring class (remove the last member name)
                        if (id.isStatic() && imp.contains(".")) {
                            String declaringClass = imp.substring(0, imp.lastIndexOf('.'));
                            importFQNs.add(declaringClass);
                        }
                    }
                }
            });

            // Simple name -> possible FQNs (from definitionMap, for fallback)
            Map<String, List<String>> simpleNameToFQNs = new HashMap<>();
            definitionMap.keySet().forEach(fqn -> {
                String simple = fqn.substring(fqn.lastIndexOf('.') + 1);
                simpleNameToFQNs.computeIfAbsent(simple, k -> new ArrayList<>()).add(fqn);
            });

            // Diagnostic: Record resolved FQNs in this file (for troubleshooting)
            Set<String> resolvedFQNsInThisFile = new TreeSet<>();
            Set<String> matchedDependenciesThisFile = new TreeSet<>();

            // Create final backups before visitor for safe reference in anonymous inner class
            final String finalCurrentPackage = currentPackage;
            final Set<String> finalImportFQNs = Collections.unmodifiableSet(importFQNs);
            final Set<String> finalWildcardImports = Collections.unmodifiableSet(wildcardImports);
            final Set<String> finalStaticWildcardImports = Collections.unmodifiableSet(staticWildcardImports);
            final Map<String, List<String>> finalSimpleNameToFQNs = Collections.unmodifiableMap(simpleNameToFQNs);
            final String finalFileA = fileA;
            final Set<String> finalResolvedFQNsInThisFile = resolvedFQNsInThisFile;
            final Set<String> finalMatchedDependenciesThisFile = matchedDependenciesThisFile;

            // visitor
            cu.accept(new ASTVisitor() {
                private void handleBinding(IBinding binding) {
                    if (binding == null) return;
                    ITypeBinding declaringType = getDeclaringTypeBinding(binding);
                    if (declaringType == null) return;

                    // Skip problem bindings (unresolved types that return simple names only)
                    if (declaringType.isRecovered()) {
                        if (verbose) {
                            System.out.println("    [SKIPPED] Problem binding detected: " + declaringType.getName() + " (isRecovered=true)");
                        }
                        return;
                    }

                    String fqn = declaringType.getQualifiedName();
                    if (fqn == null) return;
                    finalResolvedFQNsInThisFile.add(fqn);
                    String fileB = definitionMap.get(fqn);
                    if (fileB != null && !fileB.equals(finalFileA)) {
                        if (graph.computeIfAbsent(fileB, k -> new HashSet<>()).add(finalFileA)) {
                            finalMatchedDependenciesThisFile.add(fqn + " -> " + Paths.get(projectRootPath).relativize(Paths.get(fileB)));
                            if (verbose) {
                                System.out.println("    [FOUND] " + fqn + "  (defined in " + Paths.get(projectRootPath).relativize(Paths.get(fileB)) + ")  referenced from " + Paths.get(projectRootPath).relativize(Paths.get(finalFileA)));
                            }
                        }
                    }
                }

                @Override
                public boolean visit(SimpleName node) {
                    IBinding b = node.resolveBinding();

                    // Check if this is a valid binding (not null and not a problem binding)
                    boolean isValidBinding = false;
                    if (b != null) {
                        ITypeBinding typeBinding = getDeclaringTypeBinding(b);
                        if (typeBinding != null && !typeBinding.isRecovered()) {
                            isValidBinding = true;
                            handleBinding(b);
                        }
                    }

                    // Use heuristic matching if binding is null or is a problem binding
                    if (!isValidBinding) {
                        // Fallback heuristic: When binding is null or a problem binding, check if simple name matches known type simple names
                        String id = node.getIdentifier();
                        List<String> candidates = finalSimpleNameToFQNs.get(id);
                        if (candidates != null && !candidates.isEmpty()) {
                            // Check for imports or same package possibilities
                            for (String cand : candidates) {
                                boolean isAccessible = false;
                                String matchReason = "";
                                
                                // 1. Check if explicitly imported
                                if (finalImportFQNs.contains(cand)) {
                                    isAccessible = true;
                                    matchReason = "explicit import";
                                }
                                
                                // 2. Check if covered by wildcard import (import com.foo.*)
                                if (!isAccessible && cand.contains(".")) {
                                    String candPackage = cand.substring(0, cand.lastIndexOf('.'));
                                    if (finalWildcardImports.contains(candPackage)) {
                                        isAccessible = true;
                                        matchReason = "wildcard import " + candPackage + ".*";
                                    }
                                }
                                
                                // 3. Check if in the same package
                                if (!isAccessible && !finalCurrentPackage.equals("<default>") && cand.contains(".")) {
                                    String candPackage = cand.substring(0, cand.lastIndexOf('.'));
                                    if (candPackage.equals(finalCurrentPackage)) {
                                        isAccessible = true;
                                        matchReason = "same package";
                                }
                                }
                                
                                // 4. Check if accessible via static wildcard import (for nested types)
                                if (!isAccessible && !finalStaticWildcardImports.isEmpty()) {
                                    for (String staticWildcard : finalStaticWildcardImports) {
                                        if (cand.startsWith(staticWildcard + ".")) {
                                            isAccessible = true;
                                            matchReason = "static wildcard import " + staticWildcard + ".*";
                                            break;
                                        }
                                    }
                                }

                                if (isAccessible) {
                                    String fileB = definitionMap.get(cand);
                                    if (fileB != null && !fileB.equals(finalFileA)) {
                                        if (graph.computeIfAbsent(fileB, k -> new HashSet<>()).add(finalFileA)) {
                                            finalMatchedDependenciesThisFile.add(cand + " (heuristic: " + matchReason + ") -> " + Paths.get(projectRootPath).relativize(Paths.get(fileB)));
                                            if (verbose) {
                                                System.out.println("    [HEURISTIC MATCH] SimpleName '" + id + "' -> " + cand + " (" + matchReason + ") from " + Paths.get(projectRootPath).relativize(Paths.get(finalFileA)));
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    return true;
                }

                @Override public boolean visit(QualifiedName node) { handleBinding(node.resolveBinding()); return true; }
                @Override public boolean visit(SimpleType node) { handleBinding(node.resolveBinding()); return true; }
                @Override public boolean visit(QualifiedType node) { handleBinding(node.resolveBinding()); return true; }
                @Override public boolean visit(ParameterizedType node) { handleBinding(node.resolveBinding()); return true; }
                @Override public boolean visit(ArrayType node) {
                    ITypeBinding tb = node.getElementType().resolveBinding();
                    handleBinding(tb);
                    return true;
                }
                @Override public boolean visit(ClassInstanceCreation node) {
                    handleBinding(node.resolveConstructorBinding());
                    handleBinding(node.getType().resolveBinding());
                    return true;
                }
                @Override public boolean visit(MethodInvocation node) { handleBinding(node.resolveMethodBinding()); return true; }
                @Override public boolean visit(SuperMethodInvocation node) { handleBinding(node.resolveMethodBinding()); return true; }
                @Override public boolean visit(FieldAccess node) { handleBinding(node.resolveFieldBinding()); return true; }
                @Override public boolean visit(SuperFieldAccess node) { handleBinding(node.resolveFieldBinding()); return true; }
                @Override public boolean visit(TypeLiteral node) {
                    Type t = node.getType();
                    if (t != null) handleBinding(t.resolveBinding());
                    return true;
                }
                @Override public boolean visit(CastExpression node) {
                    handleBinding(node.getType().resolveBinding());
                    return true;
                }
                @Override public boolean visit(InstanceofExpression node) {
                    handleBinding(node.getRightOperand().resolveBinding());
                    return true;
                }
                @Override public boolean visit(CatchClause node) {
                    handleBinding(node.getException().getType().resolveBinding());
                    return true;
                }
                @Override public boolean visit(MarkerAnnotation node) {
                    handleBinding(node.resolveTypeBinding());
                    return true;
                }
                @Override public boolean visit(NormalAnnotation node) {
                    handleBinding(node.resolveTypeBinding());
                    return true;
                }
                @Override public boolean visit(SingleMemberAnnotation node) {
                    handleBinding(node.resolveTypeBinding());
                    return true;
                }
                @Override public boolean visit(TypeParameter node) {
                    // Handle generic type parameter bounds (e.g., <T extends SomeClass>)
                    node.typeBounds().forEach(bound -> {
                        if (bound instanceof Type) {
                            handleBinding(((Type) bound).resolveBinding());
                        }
                    });
                    return true;
                }
                
                // ========== Java 8+ method references and Lambda support ==========
                @Override
                public boolean visit(ExpressionMethodReference node) {
                    // Handle method references like obj::method or Class::method
                    handleBinding(node.resolveMethodBinding());
                    return true;
                }
                
                @Override
                public boolean visit(CreationReference node) {
                    // Handle constructor references like Class::new
                    handleBinding(node.resolveMethodBinding());
                    // Also handle the type being created
                    Type type = node.getType();
                    if (type != null) {
                        handleBinding(type.resolveBinding());
                    }
                    return true;
                }
                
                @Override
                public boolean visit(TypeMethodReference node) {
                    // Handle type method references like Class::staticMethod
                    handleBinding(node.resolveMethodBinding());
                    // Also handle the type
                    Type type = node.getType();
                    if (type != null) {
                        handleBinding(type.resolveBinding());
                    }
                    return true;
                }
                
                @Override
                public boolean visit(SuperMethodReference node) {
                    // Handle super method references like super::method
                    handleBinding(node.resolveMethodBinding());
                    return true;
                }
                
                @Override
                public boolean visit(LambdaExpression node) {
                    // Handle lambda expressions with explicit parameter types
                    // e.g., (SomeClass param) -> param.doSomething()
                    node.parameters().forEach(param -> {
                        if (param instanceof SingleVariableDeclaration) {
                            SingleVariableDeclaration svd = (SingleVariableDeclaration) param;
                            Type paramType = svd.getType();
                            if (paramType != null) {
                                handleBinding(paramType.resolveBinding());
                            }
                        } else if (param instanceof VariableDeclarationFragment) {
                            // Handle inferred types if binding is available
                            VariableDeclarationFragment vdf = (VariableDeclarationFragment) param;
                            IVariableBinding vb = vdf.resolveBinding();
                            if (vb != null) {
                                handleBinding(vb.getType());
                            }
                        }
                    });
                    return true;
                }
                
                @Override
                public boolean visit(VariableDeclarationStatement node) {
                    // Handle explicit type declarations in local variables
                    Type type = node.getType();
                    if (type != null) {
                        handleBinding(type.resolveBinding());
                    }
                    return true;
                }
                
                @Override
                public boolean visit(SingleVariableDeclaration node) {
                    // Handle method parameters, catch clauses, enhanced for statements
                    Type type = node.getType();
                    if (type != null) {
                        handleBinding(type.resolveBinding());
                    }
                    return true;
                }
                
                @Override
                public boolean visit(MethodDeclaration node) {
                    // Handle method return types and thrown exceptions
                    Type returnType = node.getReturnType2();
                    if (returnType != null) {
                        handleBinding(returnType.resolveBinding());
                    }
                    // Handle thrown exceptions
                    node.thrownExceptionTypes().forEach(exType -> {
                        if (exType instanceof Type) {
                            handleBinding(((Type) exType).resolveBinding());
                        }
                    });
                    return true;
                }
                
                @Override
                public boolean visit(FieldDeclaration node) {
                    // Handle field type declarations
                    Type type = node.getType();
                    if (type != null) {
                        handleBinding(type.resolveBinding());
                    }
                    return true;
                }
            });

            // Diagnostic output (file-level summary, print only in verbose mode)
            if (this.verbose) {
                Path rel = Paths.get(projectRootPath).relativize(Paths.get(finalFileA));
                System.out.println("  Diagnostic: " + rel + "  resolvedFQNs=" + finalResolvedFQNsInThisFile);
                if (!finalMatchedDependenciesThisFile.isEmpty()) {
                    System.out.println("    Matched dependencies:");
                    finalMatchedDependenciesThisFile.forEach(s -> System.out.println("      " + s));
                }
            }
        }
        System.out.println("Phase 2: Dependency graph construction complete.");
    }


    /**
     * Get dependency edge list (relative paths)
     * Return format: List<List<String>>, each inner list is [callee relative path, caller relative path]
     */
    public List<List<String>> getEdges() {
        List<List<String>> edges = new ArrayList<>();
        graph.forEach((fileB, fileASet) -> {
            String relativeB = Paths.get(projectRootPath).relativize(Paths.get(fileB)).toString();
            fileASet.forEach(fileA -> {
                String relativeA = Paths.get(projectRootPath).relativize(Paths.get(fileA)).toString();
                edges.add(Arrays.asList(relativeB, relativeA));
            });
        });
        return edges;
    }

    // Helper function: getDeclaringTypeBinding
    private ITypeBinding getDeclaringTypeBinding(IBinding binding) {
        if (binding == null) return null;

        ITypeBinding typeBinding = null;

        if (binding instanceof ITypeBinding) {
            typeBinding = (ITypeBinding) binding;
        } else if (binding instanceof IMethodBinding) {
            typeBinding = ((IMethodBinding) binding).getDeclaringClass();
        } else if (binding instanceof IVariableBinding) {
            IVariableBinding varBinding = (IVariableBinding) binding;
            if (varBinding.isField()) {
                typeBinding = varBinding.getDeclaringClass();
            } else {
                typeBinding = varBinding.getType();
            }
        }

        if (typeBinding == null) return null;

        if (typeBinding.isArray()) {
            typeBinding = typeBinding.getElementType();
        }

        return typeBinding.getErasure();
    }

    // State machine
    private enum VisitState { UNVISITED, VISITING, VISITED }
    
    /**
     * Public startup method
     */
    public List<String> analyze() throws Exception {
        buildDefinitionMap();

        if (definitionMap.isEmpty()) {
            System.err.println("Warning: Could not parse any type definitions from target files.");
            System.err.println("Returning original file list (maintaining original order).");
            // Return original file list to avoid data loss
            return new ArrayList<>(targetFiles);
        }

        findDependencies();

        System.out.println("\n--- Dependency Graph (B -> A) ---");
        
        if (graph.isEmpty()) {
            System.out.println("  [Analysis Result]: No dependencies found between specified target files.");
        } else {
            graph.forEach((b, aSet) -> {
                Path bRelative = Paths.get(this.projectRootPath).relativize(Paths.get(b));
                System.out.println("  " + bRelative + " (depended upon)");
                
                aSet.forEach(a -> {
                    Path aRelative = Paths.get(this.projectRootPath).relativize(Paths.get(a));
                    System.out.println("    -> " + aRelative + " (dependent)");
                });
            });
        }

        return detectCycleAndSort();
    }

    // Cycle detection and topological sorting
    private List<String> detectCycleAndSort() throws Exception {
        Map<String, VisitState> states = new HashMap<>();
        for (String file : targetFiles) {
            states.put(file, VisitState.UNVISITED);
        }

        LinkedList<String> sortedList = new LinkedList<>();

        for (String file : targetFiles) {
            if (states.get(file) == VisitState.UNVISITED) {
                dfs(file, states, sortedList);
            }
        }
        
        return sortedList;
    }

    // DFS helper method
    private void dfs(String node, Map<String, VisitState> states, LinkedList<String> sortedList) throws Exception {
        states.put(node, VisitState.VISITING);

        for (String neighbor : graph.getOrDefault(node, Collections.emptySet())) {
            if (!states.containsKey(neighbor)) continue; 
            
            VisitState state = states.get(neighbor);

            if (state == VisitState.VISITING) {
                throw new Exception("Dependency cycle detected! " + node + " and " + neighbor + " depend on each other.");
            }
            if (state == VisitState.UNVISITED) {
                dfs(neighbor, states, sortedList);
            }
        }

        states.put(node, VisitState.VISITED);
        sortedList.addFirst(node);
    }


    // ********** helper: Convert file path to unitName expected by JDT **********
    private String makeUnitName(String absFilePath) {
        try {
            String normalized = normalizePath(absFilePath);
            // Try to get relative path based on each sourcePath
            for (String src : sourcePaths) {
                String normalizedSrc = normalizePath(src);
                if (normalized.startsWith(normalizedSrc)) {
                    String rel = normalized.substring(normalizedSrc.length());
                    // Remove leading separator
                    if (rel.startsWith(File.separator)) rel = rel.substring(1);
                    // JDT prefers '/' separator
                    rel = rel.replace(File.separatorChar, '/');
                    return rel;
                }
            }
            // Fallback: Use filename (fallback when relative path fails)
            return Paths.get(absFilePath).getFileName().toString().replace(File.separatorChar, '/');
        } catch (Exception e) {
            return Paths.get(absFilePath).getFileName().toString().replace(File.separatorChar, '/');
        }
    }



    // ************************************************
    // *************** Main method: Start here *****************
    // ************************************************
    public static void main(String[] args) {
        
        if (args.length < 1) {
            System.err.println("Error: At least one argument is required.");
            System.err.println("Usage: mvn exec:java -Dexec.mainClass=\"se.libmig.ParseFileTopSort\" -Dexec.args=\"<projectRootPath> [--verbose]\"");
            System.exit(1);
        }

        String projectRootPath = args[0];
        boolean verbose = false;
        if (args.length >= 2 && "--verbose".equals(args[1])) {
            verbose = true;
        }
        String targetFilesJsonPath = Paths.get(projectRootPath, "__cache", "target_file.json").toString();
        
        System.out.println("Analyzer starting...");
        System.out.println("  Target project root: " + projectRootPath);
        System.out.println("  Target files JSON: " + targetFilesJsonPath + " (auto-detected)");

        try {
            // --- 2. Prepare JDT context ---

            // A. Load Classpath
            Path classpathPath = Paths.get(projectRootPath, "__cache", "classpath_before.txt");
            if (!Files.exists(classpathPath)) {
                throw new IOException("Classpath file not found: " + classpathPath);
            }
            System.out.println("  Classpath file path: " + classpathPath);
            
            String classpathString = Files.readString(classpathPath);
            String separator = System.getProperty("os.name").toLowerCase().contains("win") ? ";" : ":";

            String[] classpathEntries = Arrays.stream(classpathString.split(separator))
                                              .map(String::trim)
                                              .filter(entry -> !entry.isEmpty())
                                              .toArray(String[]::new);

            System.out.println("  Successfully loaded " + classpathEntries.length + " classpath entries.");

            // B. Load and parse target files JSON
            String jsonContent = Files.readString(Paths.get(targetFilesJsonPath));
            JSONArray jsonArray = new JSONArray(jsonContent);
            
            List<String> relativeTargetFiles = new ArrayList<>();
            List<String> absoluteTargetFiles = new ArrayList<>();
            for (int i = 0; i < jsonArray.length(); i++) {
                String relativePath = jsonArray.getString(i);
                relativeTargetFiles.add(relativePath); // Store relative paths for step C
                absoluteTargetFiles.add(Paths.get(projectRootPath, relativePath).toString()); // Store absolute paths for analysis
            }
            System.out.println("  Successfully loaded " + absoluteTargetFiles.size() + " target files.");

            // C. Auto-detect Source Paths
            String[] sourcePaths = findSourceRootPaths(projectRootPath, relativeTargetFiles);
            
            if (sourcePaths.length == 0) {
                 System.err.println("Warning: Could not auto-detect any source directories in target files.");
                 sourcePaths = new String[] { Paths.get(projectRootPath, "src", "main", "java").toString() };
                 System.err.println("Falling back to default source directory: " + sourcePaths[0]);
            } else {
                System.out.println("  Auto-detected " + sourcePaths.length + " source directories: " + Arrays.toString(sourcePaths));
            }

            // --- 3. Run analysis ---
            ParseFileTopSort analyzer = new ParseFileTopSort(projectRootPath, sourcePaths, classpathEntries, absoluteTargetFiles, verbose);
            List<String> sortedFiles = analyzer.analyze();
            
            System.out.println("\n--- Topological Sort Result (dependencies first) ---");
            int i = 1;
            for (String file : sortedFiles) {
                Path relative = Paths.get(projectRootPath).relativize(Paths.get(file));
                System.out.println((i++) + ". " + relative);
            }
            
            // --- 4. Output results to JSON files ---
            Path cacheDir = Paths.get(projectRootPath, "__cache");
            
            // 4.1 Output edge relations to target_file_calls.json
            Path callsJsonPath = cacheDir.resolve("target_file_calls.json");
            List<List<String>> edges = analyzer.getEdges();
            JSONArray edgesArray = new JSONArray(edges);
            Files.writeString(callsJsonPath, edgesArray.toString(2)); // Formatted output with 2-space indentation
            System.out.println("\n  Output edge relations to: " + callsJsonPath);
            System.out.println("  Number of edges: " + edges.size());
            
            // 4.2 Reorder target_file.json by topological order
            List<String> sortedRelativePaths = sortedFiles.stream()
                .map(absPath -> Paths.get(projectRootPath).relativize(Paths.get(absPath)).toString())
                .toList();

            // Verify that new and old entries are identical (only order is different)
            Set<String> originalSet = new HashSet<>(relativeTargetFiles);
            Set<String> sortedSet = new HashSet<>(sortedRelativePaths);

            if (!originalSet.equals(sortedSet)) {
                System.err.println("\n[Warning] Topological sort result does not match original file list!");
                System.err.println("  Original file count: " + originalSet.size());
                System.err.println("  Sorted file count: " + sortedSet.size());

                // Find missing and extra files
                Set<String> missing = new HashSet<>(originalSet);
                missing.removeAll(sortedSet);
                Set<String> extra = new HashSet<>(sortedSet);
                extra.removeAll(originalSet);

                if (!missing.isEmpty()) {
                    System.err.println("  Missing files:");
                    missing.forEach(f -> System.err.println("    - " + f));
                }
                if (!extra.isEmpty()) {
                    System.err.println("  Extra files:");
                    extra.forEach(f -> System.err.println("    + " + f));
                }

                System.err.println("\n[Safety Protection] Will not overwrite target_file.json, keeping original content.");
            } else {
                // Safe: entries match, only order is different
                JSONArray sortedArray = new JSONArray(sortedRelativePaths);
                Files.writeString(Paths.get(targetFilesJsonPath), sortedArray.toString(2));
                System.out.println("  Reordered target_file.json by topological order");
            }
            
            System.out.println("\nAnalysis complete.");

        } catch (Exception e) {
            System.err.println("\n[!!] Analysis failed:");
            e.printStackTrace();
        }
    }


    private static String[] findSourceRootPaths(String projectRootPath, List<String> relativeTargetFiles) {
        Set<String> sourceRoots = new HashSet<>();
        Set<String> defaultPackageDirs = new HashSet<>();
        Pattern packagePattern = Pattern.compile("^\\s*package\\s+([\\w\\.]+);");

        for (String relativePath : relativeTargetFiles) {
            Path absPath = Paths.get(projectRootPath, relativePath).toAbsolutePath();
            if (!Files.exists(absPath)) {
                System.err.println("  Warning: Skipping non-existent file during source path auto-detection: " + relativePath);
                continue;
            }

            String packageName = null;
            try (BufferedReader reader = Files.newBufferedReader(absPath, StandardCharsets.UTF_8)) {
                String line;
                boolean inBlockComment = false;
                
                while ((line = reader.readLine()) != null) {
                    String trimmedLine = line.trim();
                    
                    // Skip empty lines
                    if (trimmedLine.isEmpty()) {
                        continue;
                    }
                    
                    // Handle block comments
                    if (inBlockComment) {
                        if (trimmedLine.contains("*/")) {
                            inBlockComment = false;
                            // Check if there is content after */
                            int endIndex = trimmedLine.indexOf("*/") + 2;
                            if (endIndex < trimmedLine.length()) {
                                trimmedLine = trimmedLine.substring(endIndex).trim();
                            } else {
                                continue;
                            }
                        } else {
                            continue;
                        }
                    }
                    
                    // Check if block comment starts
                    if (trimmedLine.startsWith("/*")) {
                        if (trimmedLine.contains("*/")) {
                            // Single-line block comment /* ... */, check if there is content after
                            int endIndex = trimmedLine.indexOf("*/") + 2;
                            if (endIndex < trimmedLine.length()) {
                                trimmedLine = trimmedLine.substring(endIndex).trim();
                                // Continue processing remaining content
                            } else {
                                continue;
                            }
                        } else {
                            inBlockComment = true;
                            continue;
                        }
                    }
                    
                    // Skip single-line comments
                    if (trimmedLine.startsWith("//")) {
                        continue;
                    }
                    
                    // Skip annotations (allowed before package declaration)
                    if (trimmedLine.startsWith("@")) {
                        continue;
                    }
                    
                    // Try to match package declaration
                    Matcher matcher = packagePattern.matcher(trimmedLine);
                    if (matcher.find()) {
                        packageName = matcher.group(1);
                        break; // Found it, stop reading
                    }
                    
                    // If other code elements are encountered, it's in default package
                    if (trimmedLine.startsWith("import ") ||
                        trimmedLine.startsWith("public ") ||
                        trimmedLine.startsWith("private ") ||
                        trimmedLine.startsWith("protected ") ||
                        trimmedLine.startsWith("class ") ||
                        trimmedLine.startsWith("interface ") ||
                        trimmedLine.startsWith("enum ") ||
                        trimmedLine.startsWith("record ")) {
                        break; // Stop, it's in default package
                    }
                }
            } catch (Exception e) {
                System.err.println("  Warning: Skipping file during source path auto-detection: " + relativePath + " (" + e.getMessage() + ")");
                continue;
            }

            try {
                String absPathStr = absPath.toString();
                if (packageName != null) {
                    String packageAsPath = packageName.replace('.', File.separatorChar);
                    int index = absPathStr.lastIndexOf(packageAsPath);

                    if (index != -1) {
                        String sourceRoot = absPathStr.substring(0, index);
                        if (sourceRoot.endsWith(File.separator)) {
                            sourceRoot = sourceRoot.substring(0, sourceRoot.length() - 1);
                        }
                        sourceRoots.add(sourceRoot);
                    }
                } else {
                    // Collect default package directories to find common parent later
                    defaultPackageDirs.add(absPath.getParent().toString());
                }
            } catch (Exception e) {
                 System.err.println("  Warning: Error deriving source path from package name: " + relativePath);
            }
        }

        // Find common parent directory for default package files
        if (!defaultPackageDirs.isEmpty()) {
            if (defaultPackageDirs.size() == 1) {
                sourceRoots.add(defaultPackageDirs.iterator().next());
            } else {
                // Find the shortest common parent
                String commonParent = findCommonParent(defaultPackageDirs);
                if (commonParent != null) {
                    sourceRoots.add(commonParent);
                } else {
                    // Fallback: add all unique directories
                    sourceRoots.addAll(defaultPackageDirs);
                }
            }
        }

        return sourceRoots.toArray(new String[0]);
    }

    /**
     * Find common parent directory for a set of paths
     */
    private static String findCommonParent(Set<String> paths) {
        if (paths == null || paths.isEmpty()) return null;

        String[] pathArray = paths.toArray(new String[0]);
        if (pathArray.length == 1) return pathArray[0];

        // Split all paths into components
        String[][] components = new String[pathArray.length][];
        for (int i = 0; i < pathArray.length; i++) {
            components[i] = pathArray[i].split(Pattern.quote(File.separator));
        }

        // Find common prefix
        StringBuilder common = new StringBuilder();
        int minLength = Integer.MAX_VALUE;
        for (String[] comp : components) {
            minLength = Math.min(minLength, comp.length);
        }

        for (int i = 0; i < minLength; i++) {
            String current = components[0][i];
            boolean allMatch = true;
            for (int j = 1; j < components.length; j++) {
                if (!current.equals(components[j][i])) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                if (common.length() > 0) {
                    common.append(File.separator);
                }
                common.append(current);
            } else {
                break;
            }
        }

        return common.length() > 0 ? common.toString() : null;
    }
}

