// Static scan of a Java codebase for the code-auditor skill: size, long methods, smells,
// test statistics, build tooling and dependency bloat. Single file, JDK 17+, no dependencies.
//
// Usage: java AuditScan.java <repo-path> [--format md|json] [--top N]
//
// Regex-based: the output is a list of leads to check in the code, not a verdict.

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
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

public class AuditScan {

    static final Set<String> SKIP_DIRS = Set.of(".git", "target", "build", "out", ".gradle", ".idea", "node_modules",
            "generated", "generated-sources");
    static final Set<String> CONTROL_WORDS = Set.of("if", "for", "while", "switch", "catch", "synchronized", "return", "new",
            "else", "try", "do", "throw", "record", "class", "interface", "enum");

    record Smell(String key, Pattern pattern, String description) {}

    static final List<Smell> SMELLS = List.of(
            smell("catch-generic", "catch\\s*\\(\\s*(?:final\\s+)?(?:Exception|Throwable|RuntimeException)\\s+\\w+\\s*\\)",
                    "Catches Exception/Throwable/RuntimeException"),
            smell("empty-catch", "catch\\s*\\([^)]*\\)\\s*\\{\\s*\\}", "Empty catch block"),
            smell("print-stack-trace", "\\.printStackTrace\\(\\s*\\)", "printStackTrace() instead of a logger"),
            smell("system-out", "System\\.(?:out|err)\\.print", "System.out/err used for output"),
            smell("return-null", "\\breturn\\s+null\\s*;", "Returns null"),
            smell("field-injection", "@Autowired\\s+(?:(?:private|protected|public)\\s+)?[\\w<>,.?\\s\\[\\]]+\\s+\\w+\\s*;",
                    "Field injection with @Autowired"),
            smell("legacy-date", "\\bnew\\s+Date\\s*\\(|\\bSimpleDateFormat\\b|\\bCalendar\\.getInstance\\b",
                    "Legacy Date/Calendar/SimpleDateFormat"),
            smell("double-money", "(?i)\\b(?:double|float)\\s+\\w*(?:price|amount|balance|salary|fee|money|tax)\\w*",
                    "double/float used for money"),
            smell("raw-thread", "\\bnew\\s+Thread\\s*\\(", "Raw Thread creation"),
            smell("mutable-static", "(?m)^\\s*(?:(?:public|protected|private)\\s+)?static\\s+(?!.*\\bfinal\\b)"
                    + "(?!(?:class|interface|enum|record|abstract|void)\\b)[\\w<>\\[\\],.?\\s]+\\s+\\w+\\s*(?:=[^;]*)?;",
                    "Mutable static field"),
            smell("suppress-warnings", "@SuppressWarnings", "@SuppressWarnings"),
            smell("thread-sleep", "\\bThread\\.sleep\\s*\\(", "Thread.sleep"),
            smell("eager-fetch", "FetchType\\.EAGER", "JPA association fetched EAGER"),
            smell("enum-ordinal", "EnumType\\.ORDINAL", "Enum persisted as ORDINAL"),
            smell("transactional-private", "@Transactional\\b(?:\\([^)]*\\))?\\s+(?:(?:static|final)\\s+)*private\\b",
                    "@Transactional on a private method (ignored)"));
    // Matched on the raw source, because the comment stripper removes them.
    static final Smell TODO = smell("todo", "\\b(?:TODO|FIXME|XXX)\\b", "TODO/FIXME left in code");

    static final Pattern NAME_SMELL = Pattern.compile("(?:Util|Utils|Helper|Helpers|Manager)$");
    static final Pattern METHOD_RE = Pattern.compile(
            "(?:(?:public|protected|private|static|final|synchronized|abstract|native|default)\\s+)*"
            + "(?:<[^>{};]+>\\s+)?([\\w<>\\[\\],.?]+(?:\\s*<[^>{};]*>)?)\\s+(\\w+)\\s*\\(([^;{}]*)\\)\\s*(?:throws\\s+[\\w.,\\s]+)?\\{");
    static final Pattern CTOR_RE = Pattern.compile(
            "(?:public|protected|private)\\s+([A-Z]\\w*)\\s*\\(([^;{}]*)\\)\\s*(?:throws\\s+[\\w.,\\s]+)?\\{");
    static final Pattern TYPE_RE = Pattern.compile("\\b(class|interface|enum|record)\\s+([A-Z]\\w*)");
    static final Pattern IMPLEMENTS_RE = Pattern.compile("\\bclass\\s+(\\w+)[^{]*?\\bimplements\\s+([^{]+)\\{");
    static final Pattern FINAL_FIELD_RE = Pattern.compile("(?m)^\\s*private\\s+final\\s+(?!static\\b)[\\w<>\\[\\],.?\\s]+\\s+\\w+\\s*;");
    // @Test (or a variant) right before the method header, optionally followed by other annotations.
    static final Pattern TEST_ANNOTATION_RE = Pattern.compile(
            "@(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\\b(?:\\([^()]*\\))?\\s*"
            + "(?:@[\\w.]+(?:\\((?:[^()]|\\([^()]*\\))*\\))?\\s*)*$");
    static final Pattern ASSERT_RE = Pattern.compile(
            "\\b(?:assert\\w*|verify\\w*|expect\\w*|should\\w*|then\\w*|fail)\\s*\\(|\\.andExpect\\(|\\.isEqualTo\\(");
    static final Pattern EXPECTS_THROW = Pattern.compile("assertThrows|expected\\s*=");

    // Libraries that do the same job. Two or more from one group usually means bloat or a half-finished migration.
    static final Map<String, Map<String, String>> OVERLAPS = new LinkedHashMap<>();
    static {
        OVERLAPS.put("JSON", ordered("Jackson", "com\\.fasterxml\\.jackson|tools\\.jackson",
                "Gson", "com\\.google\\.code\\.gson|['\":]gson['\":]", "org.json", "<groupId>org\\.json</groupId>|org\\.json:json",
                "Fastjson", "fastjson", "json-simple", "json-simple", "Moshi", "squareup\\.moshi"));
        OVERLAPS.put("Logging backend", ordered("Logback", "logback-classic", "Log4j 2", "log4j-core|spring-boot-starter-log4j2",
                "slf4j-simple", "slf4j-simple", "Log4j 1", "<groupId>log4j</groupId>|['\"]log4j:log4j"));
        OVERLAPS.put("HTTP client", ordered("OkHttp", "okhttp", "Apache HttpClient", "httpclient5?\\b|httpcomponents",
                "Feign", "openfeign|feign-core", "Retrofit", "retrofit", "Unirest", "unirest", "Async HTTP Client", "async-http-client"));
        OVERLAPS.put("Web stack", ordered("Spring MVC", "spring-boot-starter-web(?:mvc)?\\b(?!-?flux)",
                "Spring WebFlux", "spring-boot-starter-webflux"));
        OVERLAPS.put("Object mapping", ordered("MapStruct", "org\\.mapstruct", "ModelMapper", "modelmapper", "Dozer", "dozer",
                "Orika", "orika"));
        OVERLAPS.put("Utilities", ordered("Guava", "com\\.google\\.guava", "Commons Lang", "commons-lang3?\\b", "Vavr", "io\\.vavr"));
        OVERLAPS.put("Mocking", ordered("Mockito", "mockito", "EasyMock", "easymock", "PowerMock", "powermock", "JMockit", "jmockit"));
        OVERLAPS.put("Test framework", ordered("JUnit 5+", "junit-jupiter|spring-boot-starter-[\\w-]*test",
                "JUnit 4", "<artifactId>junit</artifactId>|['\"]junit:junit|junit-vintage", "TestNG", "testng"));
    }
    static final Map<String, String> LEGACY = ordered(
            "Joda-Time (use java.time)", "joda-time",
            "JUnit 4 (use JUnit Jupiter)", "<artifactId>junit</artifactId>|['\"]junit:junit|junit-vintage",
            "PowerMock (unmaintained; refactor for testability)", "powermock",
            "Log4j 1.x (end of life)", "<groupId>log4j</groupId>|['\"]log4j:log4j",
            "Commons Lang 2 (use commons-lang3)", "<artifactId>commons-lang</artifactId>|['\"]commons-lang:commons-lang",
            "javax.* EE APIs (Boot 3+ uses jakarta.*)", "<groupId>javax\\.(?:persistence|servlet|validation|annotation)</groupId>",
            "Springfox (use springdoc-openapi)", "springfox");
    static final Map<String, String> TOOLING = ordered(
            "spring-boot", "spring-boot", "lombok", "lombok",
            "junit5", "junit-jupiter|junit\\.jupiter|spring-boot-starter-[\\w-]*test",
            "mockito", "mockito|spring-boot-starter-[\\w-]*test", "assertj", "assertj|spring-boot-starter-[\\w-]*test",
            "testcontainers", "testcontainers", "archunit", "archunit", "jacoco", "jacoco", "pitest", "pitest",
            "spotbugs", "spotbugs", "pmd", "\\bpmd\\b", "checkstyle", "checkstyle", "errorprone", "error_prone|errorprone",
            "sonar", "sonar", "owasp-dependency-check", "dependency-check");

    public static void main(String[] args) throws IOException {
        String path = null, format = "md";
        int top = 10;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--format" -> format = args[++i];
                case "--top" -> top = Integer.parseInt(args[++i]);
                default -> path = args[i];
            }
        }
        if (path == null) {
            System.err.println("Usage: java AuditScan.java <repo-path> [--format md|json] [--top N]");
            System.exit(2);
        }
        Path root = Path.of(path);
        if (!Files.isDirectory(root)) {
            System.err.println("Not a directory: " + path);
            System.exit(1);
        }
        Map<String, Object> result = scan(root, top);
        System.out.print(format.equals("json") ? Json.write(result) + "\n" : markdown(result));
    }

    // ---------------------------------------------------------------- scanning

    @SuppressWarnings("unchecked")
    static Map<String, Object> scan(Path root, int top) throws IOException {
        List<Path> mainFiles = new ArrayList<>(), testFiles = new ArrayList<>();
        for (Path p : walk(root)) {
            if (p.toString().endsWith(".java")) (isTestFile(p) ? testFiles : mainFiles).add(p);
        }
        Map<String, List<String>> smells = new LinkedHashMap<>();
        List<Map<String, Object>> classes = new ArrayList<>(), methods = new ArrayList<>();
        List<String> nameSmells = new ArrayList<>(), testSleep = new ArrayList<>(), noAssert = new ArrayList<>();
        Set<String> interfaces = new LinkedHashSet<>();
        Map<String, Set<String>> implementers = new HashMap<>();
        int mainLoc = 0, testLoc = 0, testCount = 0;

        for (Path path : concat(mainFiles, testFiles)) {
            String raw;
            try {
                raw = Files.readString(path, StandardCharsets.UTF_8);
            } catch (IOException e) {
                raw = new String(Files.readAllBytes(path), StandardCharsets.ISO_8859_1);
            }
            String code = stripCode(raw);
            Lines lines = new Lines(code);
            int loc = (int) code.lines().filter(l -> !l.isBlank()).count();
            String rel = rel(root, path);

            if (testFiles.contains(path)) {
                testLoc += loc;
                for (MethodSpan m : findMethods(code, lines)) {
                    String window = code.substring(Math.max(0, m.headerPos - 300), m.headerPos);
                    if (TEST_ANNOTATION_RE.matcher(window).find()) {
                        testCount++;
                        String body = code.substring(m.bodyStart, m.bodyEnd);
                        if (!ASSERT_RE.matcher(body).find() && !EXPECTS_THROW.matcher(window + body).find()) {
                            noAssert.add(m.name + " at " + rel + ":" + m.startLine);
                        }
                    }
                }
                Matcher sleep = smellPattern("thread-sleep").matcher(code);
                while (sleep.find()) testSleep.add(rel + ":" + matchLine(lines, sleep));
                continue;
            }

            mainLoc += loc;
            List<String[]> types = new ArrayList<>();
            Matcher t = TYPE_RE.matcher(code);
            while (t.find()) types.add(new String[] {t.group(1), t.group(2)});
            String fileName = path.getFileName().toString();
            String primary = types.stream().filter(x -> !x[0].equals("interface")).map(x -> x[1]).findFirst()
                    .orElse(types.isEmpty() ? fileName.substring(0, fileName.length() - 5) : types.get(0)[1]);
            Map<String, Object> cls = new LinkedHashMap<>();
            cls.put("file", rel);
            cls.put("type", primary);
            cls.put("loc", loc);
            cls.put("final_fields", topLevelFinalFields(code));
            classes.add(cls);
            for (String[] type : types) {
                if (type[0].equals("interface")) interfaces.add(type[1]);
                if (type[0].equals("class") && NAME_SMELL.matcher(type[1]).find()) nameSmells.add(type[1] + " (" + rel + ")");
            }
            Matcher impl = IMPLEMENTS_RE.matcher(code);
            while (impl.find()) {
                for (String iface : impl.group(2).replaceAll("<[^>]*>", "").strip().split("\\s*,\\s*")) {
                    if (!iface.isEmpty()) {
                        String simple = iface.substring(iface.lastIndexOf('.') + 1);
                        implementers.computeIfAbsent(simple, k -> new LinkedHashSet<>()).add(impl.group(1));
                    }
                }
            }
            for (MethodSpan m : findMethods(code, lines)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("location", rel + ":" + m.startLine);
                row.put("method", m.name);
                row.put("lines", m.length);
                methods.add(row);
            }
            for (Smell s : SMELLS) {
                if (s.key().equals("thread-sleep")) continue;
                Matcher m = s.pattern().matcher(code);
                while (m.find()) smells.computeIfAbsent(s.key(), k -> new ArrayList<>()).add(rel + ":" + matchLine(lines, m));
            }
            Lines rawLines = new Lines(raw);
            Matcher todo = TODO.pattern().matcher(raw);
            while (todo.find()) smells.computeIfAbsent(TODO.key(), k -> new ArrayList<>()).add(rel + ":" + matchLine(rawLines, todo));
        }

        List<String> singleImpl = interfaces.stream()
                .filter(i -> implementers.getOrDefault(i, Set.of()).size() == 1)
                .map(i -> i + " -> " + implementers.get(i).iterator().next())
                .sorted().toList();
        long implSuffix = classes.stream().filter(c -> ((String) c.get("type")).endsWith("Impl")).count();
        double kloc = Math.max(mainLoc / 1000.0, 0.001);
        final int mainLocF = mainLoc, testLocF = testLoc;

        Map<String, Object> size = new LinkedHashMap<>();
        size.put("main_files", mainFiles.size());
        size.put("test_files", testFiles.size());
        size.put("main_loc", mainLoc);
        size.put("test_loc", testLoc);
        size.put("test_to_main_loc_ratio", mainLocF == 0 ? null : round2((double) testLocF / mainLocF));

        Comparator<Map<String, Object>> byLocDesc = Comparator.comparingInt(c -> -(int) c.get("loc"));
        Comparator<Map<String, Object>> byFieldsDesc = Comparator.comparingInt(c -> -(int) c.get("final_fields"));
        Comparator<Map<String, Object>> byLinesDesc = Comparator.comparingInt(m -> -(int) m.get("lines"));

        Map<String, Object> smellOut = new LinkedHashMap<>();
        smells.entrySet().stream().sorted(Comparator.comparingInt(e -> -e.getValue().size())).forEach(e -> {
            Smell s = e.getKey().equals(TODO.key()) ? TODO : SMELLS.stream().filter(x -> x.key().equals(e.getKey())).findFirst().get();
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("description", s.description());
            v.put("count", e.getValue().size());
            v.put("per_kloc", round2(e.getValue().size() / kloc));
            v.put("examples", e.getValue().subList(0, Math.min(5, e.getValue().size())));
            smellOut.put(e.getKey(), v);
        });

        Map<String, Object> design = new LinkedHashMap<>();
        design.put("interfaces_with_single_impl", first(singleImpl, top));
        design.put("single_impl_count", singleImpl.size());
        design.put("impl_suffix_classes", implSuffix);
        design.put("util_helper_manager_classes", first(nameSmells, top));

        Map<String, Object> tests = new LinkedHashMap<>();
        tests.put("test_methods", testCount);
        tests.put("tests_without_assertions", noAssert.size());
        tests.put("tests_without_assertions_examples", first(noAssert, top));
        tests.put("thread_sleep_in_tests", first(testSleep, 5));
        tests.put("thread_sleep_count", testSleep.size());

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("root", root.toAbsolutePath().normalize().toString());
        r.put("build", scanBuild(root));
        r.put("size", size);
        r.put("largest_classes", first(classes.stream().sorted(byLocDesc).toList(), top));
        r.put("classes_over_500_loc", classes.stream().filter(c -> (int) c.get("loc") > 500).count());
        r.put("many_dependencies", first(classes.stream().filter(c -> (int) c.get("final_fields") >= 8).sorted(byFieldsDesc).toList(), top));
        r.put("long_methods", first(methods.stream().filter(m -> (int) m.get("lines") > 30).sorted(byLinesDesc).toList(), top));
        r.put("methods_over_30_lines", methods.stream().filter(m -> (int) m.get("lines") > 30).count());
        r.put("methods_over_60_lines", methods.stream().filter(m -> (int) m.get("lines") > 60).count());
        r.put("method_count", methods.size());
        r.put("smells", smellOut);
        r.put("design_signals", design);
        r.put("tests", tests);
        return r;
    }

    static Map<String, Object> scanBuild(Path root) throws IOException {
        List<String[]> texts = new ArrayList<>();   // {file name, content}
        for (Path p : walk(root)) {
            String name = p.getFileName().toString();
            if (Set.of("pom.xml", "build.gradle", "build.gradle.kts", "libs.versions.toml").contains(name)) {
                texts.add(new String[] {name, new String(Files.readAllBytes(p), StandardCharsets.UTF_8)});
            }
        }
        String blob = texts.stream().map(x -> x[1]).collect(Collectors.joining("\n"));
        boolean maven = texts.stream().anyMatch(x -> x[0].equals("pom.xml"));
        String tool = maven ? "maven" : texts.isEmpty() ? "unknown" : "gradle";
        String java = null;
        for (String rx : List.of("<java\\.version>\\s*([\\d.]+)", "<maven\\.compiler\\.(?:release|source)>\\s*([\\d.]+)",
                "JavaLanguageVersion\\.of\\(\\s*(\\d+)", "(?:source|target)Compatibility\\s*=\\s*['\"]?(?:JavaVersion\\.VERSION_)?([\\d_.]+)")) {
            Matcher m = Pattern.compile(rx).matcher(blob);
            if (m.find()) { java = m.group(1).replace('_', '.'); break; }
        }
        Matcher boot = Pattern.compile("spring-boot-starter-parent</artifactId>\\s*<version>([\\w.\\-]+)"
                + "|org\\.springframework\\.boot['\"]?\\)?\\s*version\\s*['\"]([\\w.\\-]+)").matcher(blob);
        String bootVersion = boot.find() ? (boot.group(1) != null ? boot.group(1) : boot.group(2)) : null;
        List<String> present = TOOLING.entrySet().stream().filter(e -> ci(e.getValue()).matcher(blob).find())
                .map(Map.Entry::getKey).sorted().toList();
        List<String> ciFound = Stream.of(".github/workflows", ".gitlab-ci.yml", "Jenkinsfile", "azure-pipelines.yml", ".circleci")
                .filter(c -> Files.exists(root.resolve(c))).toList();

        Map<String, Object> b = new LinkedHashMap<>();
        b.put("bloat", scanBloat(blob, texts, maven));
        b.put("build_tool", tool);
        b.put("java_version", java);
        b.put("spring_boot_version", bootVersion);
        b.put("tooling_present", present);
        b.put("ci", ciFound);
        return b;
    }

    static Map<String, Object> scanBloat(String blob, List<String[]> texts, boolean maven) {
        Map<String, Object> overlaps = new LinkedHashMap<>();
        OVERLAPS.forEach((group, libs) -> {
            List<String> found = libs.entrySet().stream().filter(e -> ci(e.getValue()).matcher(blob).find())
                    .map(Map.Entry::getKey).sorted().toList();
            if (found.size() > 1) overlaps.put(group, found);
        });
        List<String> legacy = LEGACY.entrySet().stream().filter(e -> ci(e.getValue()).matcher(blob).find())
                .map(Map.Entry::getKey).sorted().toList();
        // Count one build system only: some repositories ship both a pom and a Gradle build.
        Pattern pomNoise = Pattern.compile("(?s)<dependencyManagement>.*?</dependencyManagement>|<build>.*?</build>|<profiles>.*?</profiles>");
        Pattern gradleDep = Pattern.compile("(?m)^\\s*(?:implementation|api|compileOnly|runtimeOnly|developmentOnly|testImplementation|"
                + "testCompileOnly|testRuntimeOnly|annotationProcessor)\\b");
        int declared = 0;
        for (String[] t : texts) {
            if (maven && t[0].equals("pom.xml")) {
                declared += count(Pattern.compile("<dependency>"), pomNoise.matcher(t[1]).replaceAll(""));
            } else if (!maven && t[0].startsWith("build.gradle")) {
                declared += count(gradleDep, t[1]);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("overlapping_libraries", overlaps);
        out.put("legacy_libraries", legacy);
        out.put("declared_dependencies", declared);
        return out;
    }

    // ---------------------------------------------------------------- source helpers

    record MethodSpan(String name, int startLine, int length, int headerPos, int bodyStart, int bodyEnd) {}

    static List<MethodSpan> findMethods(String code, Lines lines) {
        List<MethodSpan> found = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (Pattern rx : List.of(METHOD_RE, CTOR_RE)) {
            Matcher m = rx.matcher(code);
            while (m.find()) {
                String name;
                if (rx == METHOD_RE) {
                    String returnType = m.group(1);
                    name = m.group(2);
                    if (CONTROL_WORDS.contains(name) || CONTROL_WORDS.contains(returnType) || returnType.endsWith("new")) continue;
                } else {
                    name = m.group(1);
                }
                int brace = m.end() - 1;
                if (!seen.add(brace)) continue;
                int depth = 0, j = brace;
                for (; j < code.length(); j++) {
                    char c = code.charAt(j);
                    if (c == '{') depth++;
                    else if (c == '}' && --depth == 0) break;
                }
                j = Math.min(j, code.length() - 1);
                int start = lines.lineOf(m.start()), end = lines.lineOf(j);
                found.add(new MethodSpan(name, start, end - start + 1, m.start(), brace, j));
            }
        }
        return found;
    }

    /** Counts `private final` instance fields declared directly in the top-level type (brace depth 1). */
    static int topLevelFinalFields(String code) {
        int[] depthAt = new int[code.length() + 1];
        int depth = 0;
        for (int i = 0; i < code.length(); i++) {
            depthAt[i] = depth;
            char c = code.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') depth--;
        }
        int n = 0;
        Matcher m = FINAL_FIELD_RE.matcher(code);
        while (m.find()) {
            String s = m.group();
            if (depthAt[m.start() + s.length() - s.stripLeading().length()] == 1) n++;
        }
        return n;
    }

    /** Blanks out comments and string/char literals, keeping newlines so line numbers stay valid. */
    static String stripCode(String src) {
        StringBuilder out = new StringBuilder(src.length());
        int i = 0, n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            char next = i + 1 < n ? src.charAt(i + 1) : '\0';
            if (c == '/' && next == '/') {
                int j = src.indexOf('\n', i);
                j = j < 0 ? n : j;
                out.append(" ".repeat(j - i));
                i = j;
            } else if (c == '/' && next == '*') {
                int j = src.indexOf("*/", i + 2);
                j = j < 0 ? n : j + 2;
                out.append(src.substring(i, j).replaceAll("[^\n]", " "));
                i = j;
            } else if (src.startsWith("\"\"\"", i)) {
                int j = src.indexOf("\"\"\"", i + 3);
                j = j < 0 ? n : j + 3;
                out.append('"').append(src.substring(i + 1, Math.max(i + 1, j - 1)).replaceAll("[^\n]", " ")).append('"');
                i = j;
            } else if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < n && src.charAt(j) != c && src.charAt(j) != '\n') j += src.charAt(j) == '\\' ? 2 : 1;
                j = Math.min(j + 1, n);
                out.append(c).append(" ".repeat(Math.max(0, j - i - 2)));
                if (j - i >= 2) out.append(c);
                i = j;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /** Maps a character offset to a 1-based line number. */
    static final class Lines {
        private final int[] starts;

        Lines(String text) {
            List<Integer> s = new ArrayList<>(List.of(0));
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') s.add(i + 1);
            starts = s.stream().mapToInt(Integer::intValue).toArray();
        }

        int lineOf(int pos) {
            int idx = Arrays.binarySearch(starts, pos);
            return idx >= 0 ? idx + 1 : -idx - 1;
        }
    }

    /** Line of the first non-whitespace character of a match. */
    static int matchLine(Lines lines, Matcher m) {
        String s = m.group();
        return lines.lineOf(m.start() + s.length() - s.stripLeading().length());
    }

    static boolean isTestFile(Path p) {
        String s = p.toString().replace('\\', '/');
        return s.contains("/src/test/") || s.contains("/src/integrationTest/") || s.matches(".*(Test|Tests|IT|Spec)\\.java$");
    }

    /** Files under root in a stable (sorted) order, skipping build output and tool folders. */
    static List<Path> walk(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        walkInto(root, out);
        return out;
    }

    private static void walkInto(Path dir, List<Path> out) throws IOException {
        List<Path> children;
        try (Stream<Path> s = Files.list(dir)) {
            children = s.sorted().toList();
        } catch (IOException e) {
            return;   // unreadable folder: skip it rather than abort the whole scan
        }
        for (Path c : children) {
            if (Files.isDirectory(c)) {
                if (!SKIP_DIRS.contains(c.getFileName().toString())) walkInto(c, out);
            } else {
                out.add(c);
            }
        }
    }

    // ---------------------------------------------------------------- output

    @SuppressWarnings("unchecked")
    static String markdown(Map<String, Object> r) {
        var b = (Map<String, Object>) r.get("build");
        var s = (Map<String, Object>) r.get("size");
        var t = (Map<String, Object>) r.get("tests");
        StringBuilder o = new StringBuilder();
        o.append("# Scan: ").append(r.get("root")).append("\n\n");
        o.append("- Build: ").append(b.get("build_tool")).append(", Java ").append(orElse(b.get("java_version"), "?"));
        if (b.get("spring_boot_version") != null) o.append(", Spring Boot ").append(b.get("spring_boot_version"));
        o.append('\n');
        o.append("- Tooling found: ").append(joinOr((List<String>) b.get("tooling_present"), "none")).append('\n');
        o.append("- CI: ").append(joinOr((List<String>) b.get("ci"), "none found")).append('\n');
        o.append("- Main: ").append(s.get("main_files")).append(" files, ").append(s.get("main_loc")).append(" LOC | Test: ")
                .append(s.get("test_files")).append(" files, ").append(s.get("test_loc")).append(" LOC (ratio ")
                .append(orElse(s.get("test_to_main_loc_ratio"), "n/a")).append(")\n");
        o.append("- Methods: ").append(r.get("method_count")).append(" total, ").append(r.get("methods_over_30_lines"))
                .append(" over 30 lines, ").append(r.get("methods_over_60_lines")).append(" over 60\n");
        o.append("- Classes over 500 LOC: ").append(r.get("classes_over_500_loc")).append('\n');
        o.append("- Tests: ").append(t.get("test_methods")).append(" test methods, ").append(t.get("tests_without_assertions"))
                .append(" without assertions, ").append(t.get("thread_sleep_count")).append(" Thread.sleep calls\n");

        o.append("\n## Largest classes\n\n");
        for (var c : (List<Map<String, Object>>) r.get("largest_classes")) {
            o.append("- ").append(c.get("loc")).append(" LOC, ").append(c.get("final_fields")).append(" deps: ").append(c.get("file")).append('\n');
        }
        o.append("\n## Long methods\n\n");
        for (var m : (List<Map<String, Object>>) r.get("long_methods")) {
            o.append("- ").append(m.get("lines")).append(" lines: ").append(m.get("method")).append(" at ").append(m.get("location")).append('\n');
        }
        o.append("\n## Smells\n\n| Smell | Count | Per KLOC | Examples |\n|---|---|---|---|\n");
        for (var v : ((Map<String, Map<String, Object>>) r.get("smells")).values()) {
            List<String> ex = (List<String>) v.get("examples");
            o.append("| ").append(v.get("description")).append(" | ").append(v.get("count")).append(" | ").append(v.get("per_kloc"))
                    .append(" | ").append(String.join(", ", ex.subList(0, Math.min(3, ex.size())))).append(" |\n");
        }
        var noAssert = (List<String>) t.get("tests_without_assertions_examples");
        if (!noAssert.isEmpty()) {
            o.append("\n## Tests without assertions (verify: smoke tests or helpers?)\n\n");
            noAssert.forEach(x -> o.append("- ").append(x).append('\n'));
        }
        var d = (Map<String, Object>) r.get("design_signals");
        o.append("\n## Design signals\n\n- Interfaces with exactly one implementation: ").append(d.get("single_impl_count"))
                .append(" (check: boundary or speculative?)\n");
        ((List<String>) d.get("interfaces_with_single_impl")).forEach(x -> o.append("  - ").append(x).append('\n'));
        o.append("- Classes ending in Impl: ").append(d.get("impl_suffix_classes")).append('\n');
        o.append("- Util/Helper/Manager classes: ").append(joinOr((List<String>) d.get("util_helper_manager_classes"), "none")).append('\n');
        var many = (List<Map<String, Object>>) r.get("many_dependencies");
        if (!many.isEmpty()) {
            o.append("- Classes with 8+ final fields (possible god class):\n");
            many.forEach(c -> o.append("  - ").append(c.get("file")).append(" (").append(c.get("final_fields")).append(")\n"));
        }
        var bl = (Map<String, Object>) b.get("bloat");
        o.append("\n## Bloat signals (from build files)\n\n- Declared dependencies: ").append(bl.get("declared_dependencies")).append('\n');
        var overlaps = (Map<String, List<String>>) bl.get("overlapping_libraries");
        if (overlaps.isEmpty()) {
            o.append("- No overlapping libraries found\n");
        } else {
            o.append("- Libraries doing the same job (keep one):\n");
            overlaps.forEach((g, libs) -> o.append("  - ").append(g).append(": ").append(String.join(", ", libs)).append('\n'));
        }
        o.append("- Legacy libraries: ").append(joinOr((List<String>) bl.get("legacy_libraries"), "none")).append('\n');
        return o.toString();
    }

    // ---------------------------------------------------------------- small utilities

    static Smell smell(String key, String regex, String description) {
        return new Smell(key, Pattern.compile(regex), description);
    }

    static Pattern smellPattern(String key) {
        return SMELLS.stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow().pattern();
    }

    static Pattern ci(String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
    }

    static Map<String, String> ordered(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    static int count(Pattern p, String text) {
        int n = 0;
        Matcher m = p.matcher(text);
        while (m.find()) n++;
        return n;
    }

    static <T> List<T> first(List<T> list, int n) {
        return new ArrayList<>(list.subList(0, Math.min(n, list.size())));
    }

    static <T> List<T> concat(List<T> a, List<T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    static String rel(Path root, Path p) {
        return root.relativize(p).toString().replace('\\', '/');
    }

    static double round2(double x) {
        return Math.round(x * 100) / 100.0;
    }

    static Object orElse(Object v, Object fallback) {
        return v == null ? fallback : v;
    }

    static String joinOr(List<String> items, String empty) {
        return items.isEmpty() ? empty : String.join(", ", items);
    }

    /** Minimal JSON writer (each script is a single file, so this is repeated in PitSummary and MapCodebase). */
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
            } else if (o instanceof List<?> list) {
                if (list.isEmpty()) { sb.append("[]"); return; }
                sb.append("[\n");
                for (int i = 0; i < list.size(); i++) {
                    sb.append(pad);
                    write(list.get(i), sb, indent + 1);
                    sb.append(i + 1 < list.size() ? ",\n" : "\n");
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
