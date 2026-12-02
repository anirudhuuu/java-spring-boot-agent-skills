// Maps a Java / Spring codebase: build and modules, areas (top-level packages) and the imports
// between them, Spring components and wiring, HTTP/GraphQL/gRPC endpoints, message listeners,
// scheduled jobs, entities and relationships, config files, with Mermaid diagrams.
// Single file, JDK 17+, no dependencies.
//
// Usage: java MapCodebase.java <repo-root> [--format md|json] [--max-nodes 25]
//
// Regex-based: the output is a map to check against the code, not the truth.

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class MapCodebase {

    static final Set<String> SKIP_DIRS = Set.of(".git", "target", "build", "node_modules", ".idea", ".gradle", ".mvn", "out", "bin");

    static final Pattern PACKAGE_RE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    static final Pattern IMPORT_RE = Pattern.compile("^\\s*import\\s+(?:static\\s+)?([\\w.]+)(?:\\.\\*)?\\s*;", Pattern.MULTILINE);
    static final Pattern TYPE_DECL_RE = Pattern.compile(
            "^\\s*(?:(?:public|protected|private|abstract|final|sealed|non-sealed|static|strictfp)\\s+)*"
            + "(class|interface|enum|record|@interface)\\s+(\\w+)");
    static final Pattern METHOD_RE = Pattern.compile("^\\s*(?:(?:public|protected|private|static|final|synchronized|default|abstract)\\s+)*"
            + "(?:<[^>]+>\\s+)?[\\w.<>\\[\\],? ]+\\s+(\\w+)\\s*\\(");
    static final Pattern FIELD_RE = Pattern.compile(
            "^\\s*(?:(?:private|protected|public|final|static|transient)\\s+)*([\\w.<>, ?\\[\\]]+?)\\s+(\\w+)\\s*(?:=.*)?;");
    static final Pattern ANNOTATION_START_RE = Pattern.compile("^\\s*@(\\w+(?:\\.\\w+)*)");
    static final Pattern LEADING_ANNOTATION = Pattern.compile("^@[\\w.]+(\\s*\\((?:[^()]|\\([^()]*\\))*\\))?\\s*");
    static final Pattern INLINE_ANNOTATION = Pattern.compile("(?<=\\s)@\\w+(?:\\([^)]*\\))?\\s+");
    static final Pattern REPO_BASES = Pattern.compile(
            "\\b(Jpa|Crud|PagingAndSorting|ListCrud|ListPagingAndSorting|Mongo|Reactive\\w*|R2dbc)?Repository\\s*<\\s*(\\w+)");
    static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"]*)\"");

    static final Map<String, String> STEREOTYPES = ordered(
            "RestController", "controller", "Controller", "controller", "Service", "service", "Repository", "repository",
            "Component", "component", "Configuration", "configuration", "SpringBootApplication", "application",
            "Entity", "entity", "Embeddable", "embeddable", "MappedSuperclass", "mapped-superclass",
            "ControllerAdvice", "controller-advice", "RestControllerAdvice", "controller-advice",
            "ConfigurationProperties", "config-properties", "Document", "document");
    // null verb: @RequestMapping, whose verbs come from its method attribute.
    static final Map<String, String> HTTP_MAPPINGS = ordered("GetMapping", "GET", "PostMapping", "POST", "PutMapping", "PUT",
            "DeleteMapping", "DELETE", "PatchMapping", "PATCH", "RequestMapping", null);
    // null type: the GraphQL type comes from the typeName attribute.
    static final Map<String, String> GRAPHQL_MAPPINGS = ordered("QueryMapping", "Query", "MutationMapping", "Mutation",
            "SubscriptionMapping", "Subscription", "SchemaMapping", null, "BatchMapping", null);
    static final Map<String, String> LISTENERS = ordered("KafkaListener", "kafka", "RabbitListener", "rabbit", "JmsListener", "jms",
            "SqsListener", "sqs", "EventListener", "spring-event", "TransactionalEventListener", "spring-event",
            "ApplicationModuleListener", "spring-event");
    static final Map<String, String> RELATIONS = ordered("OneToMany", "1..*", "ManyToOne", "*..1", "OneToOne", "1..1",
            "ManyToMany", "*..*", "ElementCollection", "1..*", "Embedded", "1..1");
    static final List<String> PRODUCERS = List.of("KafkaTemplate", "RabbitTemplate", "JmsTemplate", "SqsTemplate", "StreamBridge",
            "ApplicationEventPublisher");

    record Ann(String name, String text, int line) {}

    static final class MethodInfo {
        String name; int line; List<Ann> annotations;
        MethodInfo(String name, int line, List<Ann> annotations) { this.name = name; this.line = line; this.annotations = annotations; }
    }

    static final class FieldInfo {
        String type, name; List<Ann> annotations; int line;
        FieldInfo(String type, String name, List<Ann> annotations, int line) {
            this.type = type; this.name = name; this.annotations = annotations; this.line = line;
        }
    }

    static final class TypeInfo {
        String name, kind, pkg, file, header; int line; boolean nested;
        List<String> annotations = new ArrayList<>();
        Map<String, String> annText = new LinkedHashMap<>();
        List<MethodInfo> methods = new ArrayList<>();
        List<FieldInfo> fields = new ArrayList<>();
    }

    record Parsed(String pkg, List<String> imports, List<TypeInfo> types) {}

    public static void main(String[] args) throws IOException {
        String path = null, format = "md";
        int maxNodes = 25;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--format" -> format = args[++i];
                case "--max-nodes" -> maxNodes = Integer.parseInt(args[++i]);
                default -> path = args[i];
            }
        }
        if (path == null) {
            System.err.println("Usage: java MapCodebase.java <repo-root> [--format md|json] [--max-nodes 25]");
            System.exit(2);
        }
        Path root = Path.of(path).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            System.err.println("Not a directory: " + path);
            System.exit(1);
        }
        Map<String, Object> result = analyse(root);
        System.out.print(format.equals("json") ? Json.write(result) + "\n" : markdown(result, maxNodes));
    }

    // ---------------------------------------------------------------- parsing one file

    static Parsed parseFile(String path, String src) {
        String clean = stripComments(src);
        Matcher pm = PACKAGE_RE.matcher(clean);
        String pkg = pm.find() ? pm.group(1) : "";
        List<String> imports = new ArrayList<>();
        Matcher im = IMPORT_RE.matcher(clean);
        while (im.find()) imports.add(im.group(1));
        List<String> lines = new ArrayList<>(List.of(clean.split("\n", -1)));

        List<TypeInfo> types = new ArrayList<>();
        List<Ann> pending = new ArrayList<>();
        TypeInfo current = null;
        int depth = 0, i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);
            String stripped = line.strip();
            Matcher a = ANNOTATION_START_RE.matcher(line);
            if (a.lookingAt() && !stripped.startsWith("@interface")) {
                String text = stripped;
                // Join multi-line annotations until the parentheses balance.
                while (count(text, '(') > count(text, ')') && i + 1 < lines.size()) {
                    i++;
                    text += " " + lines.get(i).strip();
                }
                String[] parts = a.group(1).split("\\.");
                String name = parts[parts.length - 1];
                // Several annotations or a declaration can follow on one line: "@Id @GeneratedValue private Long id;"
                String rest = LEADING_ANNOTATION.matcher(text).replaceFirst("");
                pending.add(new Ann(name, text.substring(0, text.length() - rest.length()).strip(), i + 1));
                if (rest.startsWith("@")) {
                    lines.set(i, rest);   // process the remaining annotations on this same line
                    continue;
                }
                if (rest.isEmpty()) {
                    i++;
                    continue;
                }
                line = stripped = rest;
            }

            // Drop annotations inside a declaration ("public @ResponseBody Vets list()") before matching it.
            line = INLINE_ANNOTATION.matcher(line).replaceAll("");
            Matcher t = TYPE_DECL_RE.matcher(line);
            Matcher method = METHOD_RE.matcher(line);
            Matcher field = FIELD_RE.matcher(line);
            if (t.lookingAt() && depth <= 1 + (current != null ? 1 : 0)) {
                StringBuilder header = new StringBuilder(line);
                for (int j = i; header.indexOf("{") < 0 && j + 1 < lines.size(); ) {
                    j++;
                    header.append(' ').append(lines.get(j).strip());
                }
                TypeInfo info = new TypeInfo();
                info.name = t.group(2);
                info.kind = t.group(1);
                info.pkg = pkg;
                info.file = path;
                info.line = i + 1;
                info.header = header.toString();
                info.nested = depth > 0;
                for (Ann p : pending) {
                    info.annotations.add(p.name());
                    info.annText.put(p.name(), p.text());
                }
                if (depth == 0 || current == null) current = info;
                types.add(info);
                pending = new ArrayList<>();
            } else if (current != null && !pending.isEmpty() && stripped.contains("(") && method.lookingAt()
                    && Stream.of("return", "new ", "if", "for", "while", "switch").noneMatch(stripped::startsWith)) {
                current.methods.add(new MethodInfo(method.group(1), i + 1, pending));
                pending = new ArrayList<>();
            } else if (current != null && !pending.isEmpty() && field.lookingAt() && !stripped.split("=", -1)[0].contains("(")) {
                current.fields.add(new FieldInfo(field.group(1).strip(), field.group(2), pending, i + 1));
                pending = new ArrayList<>();
            } else if (!stripped.isEmpty() && !stripped.startsWith("@")) {
                if (current != null && depth == 1 && field.lookingAt()) {
                    current.fields.add(new FieldInfo(field.group(1).strip(), field.group(2), List.of(), i + 1));
                }
                pending = new ArrayList<>();
            }
            depth += count(line, '{') - count(line, '}');
            i++;
        }
        return new Parsed(pkg, imports, types);
    }

    /** Removes comments but keeps line structure and string contents. */
    static String stripComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        int i = 0, n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '"' || c == '\'') {
                int j;
                if (src.startsWith("\"\"\"", i)) {
                    j = src.indexOf("\"\"\"", i + 3);
                    j = j < 0 ? n : j + 3;
                } else {
                    j = i + 1;
                    while (j < n && src.charAt(j) != c && src.charAt(j) != '\n') j += src.charAt(j) == '\\' ? 2 : 1;
                    j = Math.min(j + 1, n);
                }
                out.append(src, i, j);
                i = j;
            } else if (src.startsWith("//", i)) {
                int j = src.indexOf('\n', i);
                i = j < 0 ? n : j;
            } else if (src.startsWith("/*", i)) {
                int j = src.indexOf("*/", i + 2);
                j = j < 0 ? n : j + 2;
                out.append("\n".repeat((int) src.substring(i, j).chars().filter(ch -> ch == '\n').count()));
                i = j;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- annotation helpers

    record AnnArgs(List<String> positional, Map<String, String> attrs) {}

    /** The string literals and named attributes inside an annotation's parentheses. */
    static AnnArgs annotationArgs(String text) {
        Matcher m = Pattern.compile("\\((.*)\\)", Pattern.DOTALL).matcher(text);
        if (!m.find()) return new AnnArgs(List.of(), Map.of());
        String body = m.group(1);
        Map<String, String> attrs = new LinkedHashMap<>();
        Matcher kv = Pattern.compile("(\\w+)\\s*=\\s*(\\{[^}]*\\}|\"[^\"]*\"|[\\w.]+)").matcher(body);
        while (kv.find()) attrs.put(kv.group(1), kv.group(2));
        List<String> positional = List.of();
        if (!Pattern.compile("\\s*\\w+\\s*=").matcher(body).lookingAt()) {
            Matcher first = Pattern.compile("\\s*(\\{[^}]*\\}|\"[^\"]*\")").matcher(body);
            if (first.lookingAt()) positional = stringsOf(first.group(1));
        }
        return new AnnArgs(positional, attrs);
    }

    static List<String> stringsOf(String value) {
        List<String> out = new ArrayList<>();
        if (value == null) return out;
        Matcher m = STRING_LITERAL.matcher(value);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    @SafeVarargs
    static <T> List<T> firstNonEmpty(List<T>... options) {
        for (List<T> o : options) if (!o.isEmpty()) return o;
        return List.of();
    }

    static List<String> mappingPaths(String text) {
        AnnArgs a = annotationArgs(text);
        List<String> paths = firstNonEmpty(a.positional(), stringsOf(a.attrs().get("value")), stringsOf(a.attrs().get("path")));
        return paths.isEmpty() ? List.of("") : paths;
    }

    static String joinPath(String base, String sub) {
        return "/" + Stream.of(base, sub).map(MapCodebase::trimSlashes).filter(p -> !p.isEmpty()).collect(Collectors.joining("/"));
    }

    static String trimSlashes(String s) {
        return s.replaceAll("^/+|/+$", "");
    }

    static String genericTarget(String typeText) {
        Matcher m = Pattern.compile("<\\s*(?:[\\w.]+\\s*,\\s*)?([\\w.]+)\\s*>").matcher(typeText);
        String last = null;
        while (m.find()) last = m.group(1);
        String t = last != null ? last : typeText.strip();
        return t.substring(t.lastIndexOf('.') + 1).strip();
    }

    // ---------------------------------------------------------------- build and config

    static Map<String, Object> detectBuild(Path root) {
        Map<String, Object> info = new LinkedHashMap<>();
        String tool = null, boot = null, java = null;
        List<String> modules = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        Path pom = root.resolve("pom.xml");
        Path gradle = Stream.of("build.gradle.kts", "build.gradle").map(root::resolve).filter(Files::exists).findFirst().orElse(null);
        if (Files.exists(pom)) {
            tool = "maven";
            String text = read(pom);
            texts.add(text);
            boot = firstGroup(text, "<artifactId>spring-boot-starter-parent</artifactId>\\s*<version>([^<]+)");
            if (boot == null) boot = firstGroup(text, "<artifactId>spring-boot-dependencies</artifactId>\\s*<version>([^<]+)");
            java = firstGroup(text, "<(?:java\\.version|maven\\.compiler\\.release|maven\\.compiler\\.source)>([^<]+)");
            Matcher m = Pattern.compile("<module>([^<]+)</module>").matcher(text);
            while (m.find()) modules.add(m.group(1));
        } else if (gradle != null) {
            tool = "gradle";
            String text = read(gradle);
            texts.add(text);
            boot = firstGroup(text, "org\\.springframework\\.boot['\"]?\\)?\\s*version\\s*['\"]([^'\"]+)");
            java = firstGroup(text, "languageVersion\\s*=\\s*JavaLanguageVersion\\.of\\((\\d+)\\)");
            if (java == null) java = firstGroup(text, "sourceCompatibility\\s*=\\s*['\"]?(?:JavaVersion\\.VERSION_)?([\\d._]+)");
            Path settings = Stream.of("settings.gradle.kts", "settings.gradle").map(root::resolve).filter(Files::exists).findFirst().orElse(null);
            if (settings != null) {
                List<String> names = new ArrayList<>();
                Matcher m = Pattern.compile("['\"](:?[\\w\\-:]+)['\"]").matcher(read(settings));
                while (m.find()) {
                    String s = m.group(1);
                    if (!s.startsWith("org.") && !s.startsWith("com.")) names.add(s.replaceAll("^:+|:+$", ""));
                }
                if (!names.isEmpty()) modules.addAll(names.subList(1, names.size()));   // the first string is the root project name
            }
        }
        for (String sub : modules) {
            for (String name : List.of("pom.xml", "build.gradle", "build.gradle.kts")) {
                Path p = root.resolve(sub.replace(':', '/')).resolve(name);
                if (Files.exists(p)) texts.add(read(p));
            }
        }
        Set<String> starters = new TreeSet<>();
        Pattern starter = Pattern.compile("spring-boot-starter-([\\w-]+)");
        Pattern libs = Pattern.compile("(spring-cloud-[\\w-]+|spring-modulith[\\w-]*|flyway-core|liquibase-core|springdoc-[\\w-]+|"
                + "resilience4j-[\\w-]+|mapstruct|lombok|testcontainers|archunit[\\w-]*|jooq)");
        for (String text : texts) {
            Matcher m = starter.matcher(text);
            while (m.find()) starters.add(m.group(1));
            m = libs.matcher(text);
            while (m.find()) starters.add("lib:" + m.group(1));
        }
        starters.remove("parent");
        info.put("tool", tool);
        info.put("spring_boot", boot);
        info.put("java", java);
        info.put("modules", modules);
        info.put("starters", new ArrayList<>(starters));
        return info;
    }

    static List<Map<String, Object>> findConfig(Path root, List<Path> files) {
        List<Map<String, Object>> configs = new ArrayList<>();
        Pattern configName = Pattern.compile("(application|bootstrap)(-[\\w]+)?\\.(ya?ml|properties)");
        Pattern topKey = Pattern.compile("^([a-z][\\w-]*)[.:]");
        for (Path p : files) {
            String full = p.toString().replace('\\', '/');
            if (!configName.matcher(p.getFileName().toString()).matches() || full.contains("/test/")) continue;
            String text = read(p);
            Set<String> profiles = new TreeSet<>();
            Matcher pm = Pattern.compile("on-profile:\\s*([\\w,\\s-]+)").matcher(text);
            while (pm.find()) profiles.add(pm.group(1));
            Set<String> keys = new TreeSet<>();
            for (String line : text.split("\n")) {
                Matcher k = topKey.matcher(line);
                if (k.lookingAt()) keys.add(k.group(1));
            }
            Map<String, String> flags = new LinkedHashMap<>();
            for (String key : List.of("open-in-view", "ddl-auto", "include", "show-sql")) {
                String v = firstGroup(text, Pattern.quote(key) + "\\s*[:=]\\s*([^#\\n]+)");
                if (v != null) flags.put(key, v.strip().replaceAll("^[\"']+|[\"']+$", ""));
            }
            Map<String, Object> cfg = new LinkedHashMap<>();
            cfg.put("file", full);
            cfg.put("top_level", new ArrayList<>(keys));
            cfg.put("profiles", new ArrayList<>(profiles));
            cfg.put("flags", flags);
            configs.add(cfg);
        }
        return configs;
    }

    // ---------------------------------------------------------------- analysis

    static String areaOf(String pkg, String base) {
        if (base.isEmpty() || !pkg.startsWith(base)) return pkg.isEmpty() ? "(default)" : pkg;
        String rest = pkg.substring(base.length()).replaceFirst("^\\.", "");
        return rest.isEmpty() ? "(root)" : rest.split("\\.")[0];
    }

    static String basePackage(List<String> packages, List<String> appPkgs) {
        if (!appPkgs.isEmpty()) return appPkgs.stream().min(Comparator.comparingInt(String::length)).get();
        if (packages.isEmpty()) return "";
        List<String[]> parts = packages.stream().map(p -> p.split("\\.")).toList();
        List<String> prefix = new ArrayList<>();
        for (int i = 0; ; i++) {
            final int idx = i;
            if (parts.stream().anyMatch(p -> p.length <= idx)) break;
            Set<String> segs = parts.stream().map(p -> p[idx]).collect(Collectors.toSet());
            if (segs.size() != 1) break;
            prefix.add(segs.iterator().next());
        }
        return String.join(".", prefix);
    }

    static Map<String, Object> analyse(Path root) throws IOException {
        List<Path> files = walk(root);
        List<TypeInfo> allTypes = new ArrayList<>();
        Map<String, String> filePkgs = new LinkedHashMap<>();
        Map<String, List<String>> fileImports = new LinkedHashMap<>();
        List<String> mainFiles = new ArrayList<>(), testFiles = new ArrayList<>();
        Pattern testPath = Pattern.compile("(^|/)src/(test|it|integrationTest)/");
        for (Path p : files) {
            String name = p.getFileName().toString();
            if (!name.endsWith(".java") && !name.endsWith(".kt")) continue;
            String rel = rel(root, p);
            boolean isTest = testPath.matcher(rel).find();
            (isTest ? testFiles : mainFiles).add(rel);
            if (isTest || !name.endsWith(".java")) continue;
            Parsed parsed = parseFile(rel, read(p));
            filePkgs.put(rel, parsed.pkg());
            fileImports.put(rel, parsed.imports());
            allTypes.addAll(parsed.types());
        }

        List<String> appPkgs = allTypes.stream().filter(t -> t.annotations.contains("SpringBootApplication")).map(t -> t.pkg).toList();
        List<String> packages = new ArrayList<>(new TreeSet<>(filePkgs.values()));
        String base = basePackage(packages, appPkgs);

        // Stereotypes
        Map<String, List<TypeInfo>> components = new LinkedHashMap<>();
        for (TypeInfo t : allTypes) {
            Set<String> roles = new LinkedHashSet<>();
            for (String a : t.annotations) if (STEREOTYPES.containsKey(a)) roles.add(STEREOTYPES.get(a));
            if (t.kind.equals("interface") && REPO_BASES.matcher(t.header).find()) roles.add("repository");
            for (String role : roles) components.computeIfAbsent(role, k -> new ArrayList<>()).add(t);
        }

        // Endpoints
        List<Map<String, Object>> endpoints = new ArrayList<>();
        for (TypeInfo t : allTypes) {
            if (!t.annotations.contains("RestController") && !t.annotations.contains("Controller")) continue;
            List<String> basePaths = t.annText.containsKey("RequestMapping") ? mappingPaths(t.annText.get("RequestMapping")) : List.of("");
            for (MethodInfo m : t.methods) {
                for (Ann ann : m.annotations) {
                    if (!HTTP_MAPPINGS.containsKey(ann.name())) continue;
                    String verb = HTTP_MAPPINGS.get(ann.name());
                    List<String> verbs = new ArrayList<>();
                    if (verb == null) {
                        Matcher vm = Pattern.compile("RequestMethod\\.(\\w+)").matcher(annotationArgs(ann.text()).attrs().getOrDefault("method", ""));
                        while (vm.find()) verbs.add(vm.group(1));
                        if (verbs.isEmpty()) verbs.add("ANY");
                    } else {
                        verbs.add(verb);
                    }
                    for (String bp : basePaths) for (String sub : mappingPaths(ann.text())) for (String v : verbs) {
                        endpoints.add(map("method", v, "path", joinPath(bp, sub), "handler", t.name + "." + m.name,
                                "location", t.file + ":" + m.line));
                    }
                }
            }
        }
        endpoints.sort(Comparator.comparing((Map<String, Object> e) -> (String) e.get("path")).thenComparing(e -> (String) e.get("method")));

        List<Map<String, Object>> graphql = new ArrayList<>();
        for (TypeInfo t : allTypes) for (MethodInfo m : t.methods) for (Ann ann : m.annotations) {
            if (!GRAPHQL_MAPPINGS.containsKey(ann.name())) continue;
            AnnArgs a = annotationArgs(ann.text());
            String typeName = GRAPHQL_MAPPINGS.get(ann.name());
            if (typeName == null) typeName = firstNonEmpty(stringsOf(a.attrs().get("typeName")), List.of("?")).get(0);
            String field = firstNonEmpty(a.positional(), stringsOf(a.attrs().get("field")), stringsOf(a.attrs().get("value")), List.of(m.name)).get(0);
            graphql.add(map("type", typeName, "field", field, "handler", t.name + "." + m.name, "location", t.file + ":" + m.line));
        }
        Pattern grpcBase = Pattern.compile("extends\\s+\\w+Grpc\\.\\w+ImplBase");
        List<Map<String, Object>> grpc = allTypes.stream().filter(t -> grpcBase.matcher(t.header).find())
                .map(t -> map("service", t.name, "location", t.file + ":" + t.line)).collect(Collectors.toList());

        // Messaging and jobs
        List<Map<String, Object>> listeners = new ArrayList<>(), scheduled = new ArrayList<>();
        for (TypeInfo t : allTypes) for (MethodInfo m : t.methods) for (Ann ann : m.annotations) {
            if (LISTENERS.containsKey(ann.name())) {
                AnnArgs a = annotationArgs(ann.text());
                List<String> dest = firstNonEmpty(stringsOf(a.attrs().get("topics")), stringsOf(a.attrs().get("queues")),
                        stringsOf(a.attrs().get("destination")), a.positional());
                listeners.add(map("kind", LISTENERS.get(ann.name()), "source", dest.isEmpty() ? "-" : String.join(", ", dest),
                        "handler", t.name + "." + m.name, "location", t.file + ":" + m.line));
            }
            if (ann.name().equals("Scheduled")) {
                Set<String> timing = Set.of("cron", "fixedRate", "fixedDelay", "fixedRateString", "fixedDelayString");
                String when = annotationArgs(ann.text()).attrs().entrySet().stream().filter(e -> timing.contains(e.getKey()))
                        .map(e -> e.getKey() + "=" + e.getValue()).findFirst().orElse("");
                scheduled.add(map("when", when, "handler", t.name + "." + m.name, "location", t.file + ":" + m.line));
            }
        }
        Map<String, Object> producers = new LinkedHashMap<>();
        for (List<String> imports : fileImports.values()) for (String imp : imports) {
            String simple = imp.substring(imp.lastIndexOf('.') + 1);
            if (PRODUCERS.stream().anyMatch(imp::endsWith)) producers.merge(simple, 1, (x, y) -> (int) x + (int) y);
        }

        // Entities and relationships
        Set<String> entityNames = new HashSet<>();
        for (String role : List.of("entity", "embeddable", "mapped-superclass")) {
            components.getOrDefault(role, List.of()).forEach(t -> entityNames.add(t.name));
        }
        List<Map<String, Object>> entities = new ArrayList<>(), relations = new ArrayList<>();
        for (TypeInfo t : components.getOrDefault("entity", List.of())) {
            String table = null;
            if (t.annText.containsKey("Table")) {
                List<String> names = stringsOf(annotationArgs(t.annText.get("Table")).attrs().get("name"));
                table = names.isEmpty() ? null : names.get(0);
            }
            String parent = firstGroup(t.header, "extends\\s+(\\w+)");
            entities.add(map("name", t.name, "table", table, "fields", t.fields.size(), "extends", parent, "location", t.file + ":" + t.line));
            for (FieldInfo f : t.fields) for (Ann ann : f.annotations) {
                if (!RELATIONS.containsKey(ann.name())) continue;
                String target = genericTarget(f.type);
                String fetch = ann.text().contains("FetchType.EAGER") ? "EAGER" : ann.text().contains("FetchType.LAZY") ? "LAZY" : "default";
                relations.add(map("from", t.name, "to", target, "kind", ann.name(), "card", RELATIONS.get(ann.name()),
                        "field", f.name, "fetch", fetch, "known", entityNames.contains(target)));
            }
        }
        entities.sort(Comparator.comparing(e -> (String) e.get("name")));

        // Package dependency graph, by top-level area under the base package
        Map<String, Integer> areaCounts = countDesc(filePkgs.values().stream().map(p -> areaOf(p, base)).toList());
        Map<String, Integer> edgeCounts = new LinkedHashMap<>();
        for (var e : fileImports.entrySet()) {
            String src = areaOf(filePkgs.get(e.getKey()), base);
            for (String imp : e.getValue()) {
                if (base.isEmpty() || !imp.startsWith(base + ".")) continue;
                String tgt = areaOf(imp.substring(0, imp.lastIndexOf('.')), base);
                if (!tgt.equals(src) && areaCounts.containsKey(tgt)) edgeCounts.merge(src + "\u0000" + tgt, 1, Integer::sum);
            }
        }
        List<Map<String, Object>> packageEdges = countDesc(edgeCounts).entrySet().stream().map(e -> {
            String[] ab = e.getKey().split("\u0000");
            return map("from", ab[0], "to", ab[1], "imports", e.getValue());
        }).collect(Collectors.toList());
        Set<List<String>> cycleSet = new TreeSet<>(Comparator.comparing((List<String> l) -> l.get(0)).thenComparing(l -> l.get(1)));
        for (String key : edgeCounts.keySet()) {
            String[] ab = key.split("\u0000");
            if (edgeCounts.containsKey(ab[1] + "\u0000" + ab[0])) cycleSet.add(Stream.of(ab[0], ab[1]).sorted().toList());
        }

        // Injection graph: which component depends on which (constructor parameters and fields of component types)
        Set<String> componentNames = new HashSet<>();
        for (String role : List.of("controller", "service", "repository", "component")) {
            components.getOrDefault(role, List.of()).forEach(t -> componentNames.add(t.name));
        }
        Pattern paramType = Pattern.compile("(?:final\\s+)?([A-Z]\\w*)(?:<[^>]*>)?\\s+\\w+\\s*(?:,|$)");
        List<List<String>> wiring = new ArrayList<>();
        for (String role : List.of("controller", "service", "component")) {
            for (TypeInfo t : components.getOrDefault(role, List.of())) {
                Set<String> deps = new TreeSet<>();
                Matcher ctor = Pattern.compile("\\b" + Pattern.quote(t.name) + "\\s*\\(([^)]*)\\)").matcher(read(root.resolve(t.file)));
                while (ctor.find()) {
                    Matcher pt = paramType.matcher(ctor.group(1));
                    while (pt.find()) if (componentNames.contains(pt.group(1)) && !pt.group(1).equals(t.name)) deps.add(pt.group(1));
                }
                for (FieldInfo f : t.fields) {
                    String typ = f.type.split("<")[0];
                    typ = typ.substring(typ.lastIndexOf('.') + 1);
                    if (componentNames.contains(typ) && !typ.equals(t.name)) deps.add(typ);
                }
                for (String d : deps) wiring.add(List.of(t.name, d));
            }
        }

        // Largest files: where the complexity lives
        List<Map<String, Object>> largest = mainFiles.stream()
                .map(f -> map("file", f, "lines", (int) read(root.resolve(f)).chars().filter(ch -> ch == '\n').count()))
                .sorted(Comparator.comparingInt((Map<String, Object> m) -> (int) m.get("lines")).thenComparing(m -> (String) m.get("file")).reversed())
                .limit(8).collect(Collectors.toList());

        Pattern migrationPath = Pattern.compile("db[/\\\\](migration|changelog)");
        long migrations = files.stream().filter(p -> Stream.of(".sql", ".xml", ".yaml", ".yml").anyMatch(p.toString()::endsWith))
                .filter(p -> migrationPath.matcher(p.toString()).find()).count();
        List<Path> configCandidates = files.stream().filter(p -> Stream.of(".yml", ".yaml", ".properties").anyMatch(p.toString()::endsWith)).toList();

        Map<String, Object> roleNames = new LinkedHashMap<>();
        components.forEach((role, ts) -> roleNames.put(role, ts.stream().map(t -> t.name).sorted().toList()));

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("root", root.toString());
        r.put("build", detectBuild(root));
        r.put("base_package", base);
        r.put("counts", map("main_files", mainFiles.size(), "test_files", testFiles.size(), "packages", packages.size(),
                "types", (int) allTypes.stream().filter(t -> !t.nested).count()));
        r.put("entry_points", components.getOrDefault("application", List.of()).stream().map(t -> t.file + ":" + t.line).toList());
        r.put("areas", new LinkedHashMap<String, Object>(areaCounts));
        r.put("components", roleNames);
        r.put("endpoints", endpoints);
        r.put("graphql", graphql);
        r.put("grpc", grpc);
        r.put("listeners", listeners);
        r.put("producers", producers);
        r.put("scheduled", scheduled);
        r.put("entities", entities);
        r.put("relations", relations);
        r.put("package_edges", packageEdges);
        r.put("package_cycles", new ArrayList<>(cycleSet));
        r.put("wiring", wiring);
        r.put("largest_files", largest);
        r.put("config", findConfig(root, configCandidates));
        r.put("migrations", migrations);
        return r;
    }

    // ---------------------------------------------------------------- Markdown

    static String mermaidId(String name) {
        return "n_" + name.replaceAll("\\W", "_");
    }

    /** A Mermaid node with a quoted label, so names like "(root)" aren't read as shapes. */
    static String node(String name) {
        return mermaidId(name) + "[\"" + name + "\"]";
    }

    @SuppressWarnings("unchecked")
    static String markdown(Map<String, Object> r, int maxNodes) {
        StringBuilder o = new StringBuilder();
        var b = (Map<String, Object>) r.get("build");
        var c = (Map<String, Object>) r.get("counts");
        Path root = Path.of((String) r.get("root"));
        o.append("# Codebase map: ").append(root.getFileName()).append("\n\n");
        List<String> facts = new ArrayList<>();
        facts.add("Build: " + (b.get("tool") == null ? "unknown" : b.get("tool")));
        if (b.get("spring_boot") != null) facts.add("Spring Boot " + b.get("spring_boot"));
        if (b.get("java") != null) facts.add("Java " + b.get("java"));
        facts.add(c.get("main_files") + " main / " + c.get("test_files") + " test files, " + c.get("packages") + " packages");
        if (!((String) r.get("base_package")).isEmpty()) facts.add("base package `" + r.get("base_package") + "`");
        o.append(String.join(" · ", facts)).append("\n\n");
        var modules = (List<String>) b.get("modules");
        if (!modules.isEmpty()) o.append("Modules: ").append(ticks(modules)).append("\n\n");
        var starters = (List<String>) b.get("starters");
        if (!starters.isEmpty()) o.append("Key dependencies: ").append(ticks(starters)).append("\n\n");
        var entry = (List<String>) r.get("entry_points");
        if (!entry.isEmpty()) o.append("Entry point: ").append(ticks(entry)).append("\n\n");

        o.append("## Areas (top-level packages)\n\n| Area | Files |\n|---|---|\n");
        ((Map<String, Object>) r.get("areas")).forEach((area, n) -> o.append("| `").append(area).append("` | ").append(n).append(" |\n"));
        o.append('\n');

        var edges = (List<Map<String, Object>>) r.get("package_edges");
        if (!edges.isEmpty()) {
            o.append("### Dependencies between areas\n\n");
            o.append("Arrows point from the area that imports to the area it uses. Edge labels are import counts.\n\n");
            o.append("```mermaid\nflowchart LR\n");
            edges.stream().limit(maxNodes * 2L).forEach(e -> o.append("  ").append(node((String) e.get("from"))).append(" -->|")
                    .append(e.get("imports")).append("| ").append(node((String) e.get("to"))).append('\n'));
            o.append("```\n\n");
        }
        var cycles = (List<List<String>>) r.get("package_cycles");
        if (!cycles.isEmpty()) {
            o.append("**Cycles between areas** (these make the code harder to change): ")
                    .append(cycles.stream().map(x -> "`" + x.get(0) + "` ↔ `" + x.get(1) + "`").collect(Collectors.joining(", "))).append("\n\n");
        }

        var comps = (Map<String, List<String>>) r.get("components");
        if (!comps.isEmpty()) {
            o.append("## Spring components\n\n");
            for (String role : List.of("application", "controller", "controller-advice", "service", "repository", "component",
                    "configuration", "config-properties", "entity", "embeddable", "document")) {
                if (!comps.containsKey(role)) continue;
                List<String> names = comps.get(role);
                String shown = ticks(names.subList(0, Math.min(15, names.size()))) + (names.size() > 15 ? " … +" + (names.size() - 15) : "");
                o.append("- **").append(role).append("** (").append(names.size()).append("): ").append(shown).append('\n');
            }
            o.append('\n');
        }

        var wiring = (List<List<String>>) r.get("wiring");
        if (!wiring.isEmpty()) {
            o.append("### Who calls whom (injected dependencies)\n\n```mermaid\nflowchart LR\n");
            wiring.stream().limit(maxNodes * 2L).forEach(w -> o.append("  ").append(node(w.get(0))).append(" --> ").append(node(w.get(1))).append('\n'));
            o.append("```\n\n");
        }

        var endpoints = (List<Map<String, Object>>) r.get("endpoints");
        if (!endpoints.isEmpty()) {
            o.append("## HTTP endpoints (").append(endpoints.size()).append(")\n\n| Method | Path | Handler | Location |\n|---|---|---|---|\n");
            endpoints.forEach(e -> o.append("| ").append(e.get("method")).append(" | `").append(e.get("path")).append("` | `")
                    .append(e.get("handler")).append("` | ").append(e.get("location")).append(" |\n"));
            o.append('\n');
        }
        var graphql = (List<Map<String, Object>>) r.get("graphql");
        if (!graphql.isEmpty()) {
            o.append("## GraphQL\n\n| Type | Field | Handler |\n|---|---|---|\n");
            graphql.forEach(g -> o.append("| ").append(g.get("type")).append(" | `").append(g.get("field")).append("` | `")
                    .append(g.get("handler")).append("` (").append(g.get("location")).append(") |\n"));
            o.append('\n');
        }
        var grpc = (List<Map<String, Object>>) r.get("grpc");
        if (!grpc.isEmpty()) {
            o.append("## gRPC services\n\n");
            grpc.forEach(g -> o.append("- `").append(g.get("service")).append("` (").append(g.get("location")).append(")\n"));
            o.append('\n');
        }
        var listeners = (List<Map<String, Object>>) r.get("listeners");
        var producers = (Map<String, Object>) r.get("producers");
        if (!listeners.isEmpty() || !producers.isEmpty()) {
            o.append("## Messaging and events\n\n");
            listeners.forEach(l -> o.append("- consumes **").append(l.get("kind")).append("** `").append(l.get("source")).append("` in `")
                    .append(l.get("handler")).append("` (").append(l.get("location")).append(")\n"));
            producers.forEach((p, n) -> o.append("- publishes via `").append(p).append("` in ").append(n).append(" file(s)\n"));
            o.append('\n');
        }
        var scheduled = (List<Map<String, Object>>) r.get("scheduled");
        if (!scheduled.isEmpty()) {
            o.append("## Scheduled jobs\n\n");
            scheduled.forEach(s -> o.append("- `").append(s.get("handler")).append("` ").append(s.get("when")).append(" (")
                    .append(s.get("location")).append(")\n"));
            o.append('\n');
        }

        var entities = (List<Map<String, Object>>) r.get("entities");
        var relations = (List<Map<String, Object>>) r.get("relations");
        if (!entities.isEmpty()) {
            o.append("## Data model (").append(entities.size()).append(" entities)\n\n| Entity | Table | Fields | Extends | Location |\n|---|---|---|---|---|\n");
            entities.forEach(e -> o.append("| `").append(e.get("name")).append("` | ").append(dash(e.get("table"))).append(" | ")
                    .append(e.get("fields")).append(" | ").append(dash(e.get("extends"))).append(" | ").append(e.get("location")).append(" |\n"));
            o.append('\n');
            List<Map<String, Object>> known = relations.stream().filter(x -> (boolean) x.get("known")).toList();
            if (!known.isEmpty()) {
                Map<String, String> card = Map.of("1..*", "||--o{", "*..1", "}o--||", "1..1", "||--||", "*..*", "}o--o{");
                o.append("```mermaid\nerDiagram\n");
                Set<String> seen = new HashSet<>();
                for (var x : known.subList(0, Math.min(known.size(), maxNodes * 2))) {
                    // One line per pair of entities, even when the relation is mapped on both sides.
                    String key = Stream.of((String) x.get("from"), (String) x.get("to")).sorted().collect(Collectors.joining("|"));
                    if (!seen.add(key)) continue;
                    o.append("  ").append(x.get("from")).append(' ').append(card.get(x.get("card"))).append(' ').append(x.get("to"))
                            .append(" : ").append(x.get("field")).append('\n');
                }
                o.append("```\n\n");
            }
            List<String> eager = relations.stream().filter(x -> x.get("fetch").equals("EAGER")
                            || (x.get("fetch").equals("default") && Set.of("ManyToOne", "OneToOne").contains(x.get("kind"))))
                    .map(x -> "`" + x.get("from") + "." + x.get("field") + "`").toList();
            if (!eager.isEmpty()) {
                o.append("Eager associations (explicit, or the JPA default for `@ManyToOne`/`@OneToOne`): ")
                        .append(String.join(", ", eager)).append("\n\n");
            }
        }
        long migrations = (long) r.get("migrations");
        if (migrations > 0) o.append("Schema migrations: ").append(migrations).append(" file(s) under `db/migration` or `db/changelog`.\n\n");

        var config = (List<Map<String, Object>>) r.get("config");
        if (!config.isEmpty()) {
            o.append("## Configuration\n\n");
            for (var cfg : config) {
                StringBuilder line = new StringBuilder("- `").append(root.relativize(Path.of((String) cfg.get("file"))).toString().replace('\\', '/'))
                        .append("`: ").append(String.join(", ", (List<String>) cfg.get("top_level")));
                var profiles = (List<String>) cfg.get("profiles");
                if (!profiles.isEmpty()) line.append("; profiles: ").append(String.join(", ", profiles));
                var flags = (Map<String, String>) cfg.get("flags");
                if (!flags.isEmpty()) line.append("; ").append(flags.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                        .collect(Collectors.joining(", ")));
                o.append(line).append('\n');
            }
            o.append('\n');
        }

        o.append("## Largest files\n\n");
        ((List<Map<String, Object>>) r.get("largest_files")).forEach(f -> o.append("- ").append(f.get("file")).append(" (")
                .append(f.get("lines")).append(" lines)\n"));
        return o.toString();
    }

    // ---------------------------------------------------------------- small utilities

    static String read(Path p) {
        try {
            return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";   // unreadable file: treat as empty rather than abort the whole map
        }
    }

    static List<Path> walk(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        walkInto(root, out);
        return out;
    }

    private static void walkInto(Path dir, List<Path> out) {
        List<Path> children;
        try (Stream<Path> s = Files.list(dir)) {
            children = s.sorted().toList();
        } catch (IOException e) {
            return;
        }
        for (Path c : children) {
            String name = c.getFileName().toString();
            if (Files.isDirectory(c)) {
                if (!SKIP_DIRS.contains(name) && !name.startsWith(".")) walkInto(c, out);
            } else {
                out.add(c);
            }
        }
    }

    static String rel(Path root, Path p) {
        return root.relativize(p).toString().replace('\\', '/');
    }

    static String firstGroup(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : null;
    }

    static int count(String s, char c) {
        return (int) s.chars().filter(x -> x == c).count();
    }

    /** Counts occurrences, most frequent first (ties keep first-seen order). */
    static Map<String, Integer> countDesc(Collection<String> items) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        items.forEach(i -> counts.merge(i, 1, Integer::sum));
        return countDesc(counts);
    }

    static Map<String, Integer> countDesc(Map<String, Integer> counts) {
        Map<String, Integer> out = new LinkedHashMap<>();
        counts.entrySet().stream().sorted(Comparator.comparingInt(e -> -e.getValue())).forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    static String ticks(List<String> items) {
        return items.stream().map(s -> "`" + s + "`").collect(Collectors.joining(", "));
    }

    static Object dash(Object v) {
        return v == null ? "-" : v;
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static Map<String, String> ordered(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    /** Minimal JSON writer (each script is a single file, so this is repeated in AuditScan and PitSummary). */
    static final class Json {
        static String write(Object o) {
            StringBuilder sb = new StringBuilder();
            write(o, sb, 0);
            return sb.toString();
        }

        private static void write(Object o, StringBuilder sb, int indent) {
            String pad = "  ".repeat(indent + 1), end = "  ".repeat(indent);
            if (o == null) sb.append("null");
            else if (o instanceof String str) quote(str, sb);
            else if (o instanceof Number || o instanceof Boolean) sb.append(o);
            else if (o instanceof Map<?, ?> map) {
                if (map.isEmpty()) { sb.append("{}"); return; }
                sb.append("{\n");
                int i = 0;
                for (var e : map.entrySet()) {
                    sb.append(pad);
                    quote(String.valueOf(e.getKey()), sb);
                    sb.append(": ");
                    write(e.getValue(), sb, indent + 1);
                    sb.append(++i < map.size() ? ",\n" : "\n");
                }
                sb.append(end).append('}');
            } else if (o instanceof Collection<?> list) {
                if (list.isEmpty()) { sb.append("[]"); return; }
                sb.append("[\n");
                int i = 0;
                for (Object item : list) {
                    sb.append(pad);
                    write(item, sb, indent + 1);
                    sb.append(++i < list.size() ? ",\n" : "\n");
                }
                sb.append(end).append(']');
            } else quote(o.toString(), sb);
        }

        private static void quote(String s, StringBuilder sb) {
            sb.append('"');
            for (char c : s.toCharArray()) {
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                        else sb.append(c);
                    }
                }
            }
            sb.append('"');
        }
    }
}
